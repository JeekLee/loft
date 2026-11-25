package com.jeeklee.loft.identity.infrastructure.external.avatar;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jeeklee.loft.identity.application.port.AvatarCatalog;
import com.jeeklee.loft.identity.domain.model.user.AvatarAppearance;
import com.jeeklee.loft.identity.domain.model.user.AvatarAxis;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * {@link AvatarCatalog} over M2a's {@code avatar-manifest.json} ({@code packages/art/README.md}): the option ids of
 * each axis ({@code axes[].options[].id}) and the {@code default} look. The build copies the web's
 * {@code apps/web/public/assets/art/avatar/avatar-manifest.json} to {@value #RESOURCE} on this module's classpath
 * (ruling R8; see {@code identity-infra/build.gradle.kts}), so the server and the web read the same file and no id is
 * listed by hand. Loaded once at startup; a missing or inconsistent manifest fails the startup: a missing, unknown or
 * repeated axis, a default outside its axis, or an option id longer than the {@code varchar(32)} columns (final review
 * Minors 3 and 4).
 */
@RequiredArgsConstructor
@Component
public class ManifestAvatarCatalog implements AvatarCatalog {

    static final String RESOURCE = "loft/avatar/avatar-manifest.json";

    /** The {@code varchar(32)} of the {@code app_user.avatar_*} columns (V5). */
    static final int MAX_ID_LENGTH = 32;

    private final CatalogData catalogData;

    /** A catalog from manifest bytes (tests). */
    static ManifestAvatarCatalog parse(byte[] json) {
        try {
            return new ManifestAvatarCatalog(fromManifest(new ObjectMapper().readTree(json)));
        } catch (IOException e) {
            throw new IllegalStateException("Avatar manifest is not valid JSON", e);
        }
    }

    private static JsonNode readResource() {
        ClassLoader loader = Objects.requireNonNullElse(
                ManifestAvatarCatalog.class.getClassLoader(), ClassLoader.getSystemClassLoader());
        try (InputStream in = loader.getResourceAsStream(RESOURCE)) {
            if (in == null) {
                throw new IllegalStateException(RESOURCE + " is not on the classpath (copied by the build)");
            }
            return new ObjectMapper().readTree(in);
        } catch (IOException e) {
            throw new IllegalStateException("Avatar manifest " + RESOURCE + " is not valid JSON", e);
        }
    }

    @Override
    public boolean hasOption(AvatarAxis axis, String id) {
        return catalogData.options().getOrDefault(axis, Set.of()).contains(id);
    }

    @Override
    public AvatarAppearance defaultAppearance() {
        return catalogData.defaultAppearance();
    }

    static ManifestAvatarCatalog load() {
        return new ManifestAvatarCatalog(readData());
    }

    private static CatalogData fromManifest(JsonNode manifest) {
        Map<AvatarAxis, Set<String>> byAxis = new EnumMap<>(AvatarAxis.class);
        for (JsonNode axis : manifest.path("axes")) {
            String axisId = axis.path("id").asText();
            AvatarAxis known = Arrays.stream(AvatarAxis.values())
                    .filter(candidate -> candidate.id().equals(axisId))
                    .findFirst()
                    .orElseThrow(() -> new IllegalStateException("Avatar manifest has an unknown axis " + axisId
                            + " (the server knows "
                            + Arrays.stream(AvatarAxis.values())
                                    .map(AvatarAxis::id)
                                    .toList() + ")"));
            if (byAxis.containsKey(known)) {
                throw new IllegalStateException("Avatar manifest lists the axis " + axisId + " twice");
            }
            Set<String> ids = new HashSet<>();
            for (JsonNode option : axis.path("options")) {
                String id = option.path("id").asText();
                if (id.length() > MAX_ID_LENGTH) {
                    throw new IllegalStateException("Avatar manifest option id is longer than " + MAX_ID_LENGTH
                            + " characters (the database column): " + id);
                }
                ids.add(id);
            }
            ids.remove("");
            byAxis.put(known, Set.copyOf(ids));
        }
        JsonNode defaults = manifest.path("default");
        for (AvatarAxis axis : AvatarAxis.values()) {
            Set<String> ids = byAxis.get(axis);
            if (ids == null || ids.isEmpty()) {
                throw new IllegalStateException("Avatar manifest has no options for axis " + axis.id());
            }
            String chosen = defaults.path(axis.id()).asText();
            if (!ids.contains(chosen)) {
                throw new IllegalStateException(
                        "Avatar manifest default for axis " + axis.id() + " is not one of its options: " + chosen);
            }
        }
        Map<AvatarAxis, Set<String>> options = Map.copyOf(byAxis);
        AvatarAppearance defaultAppearance = new AvatarAppearance(
                defaults.path(AvatarAxis.SKIN.id()).asText(),
                defaults.path(AvatarAxis.HAIR_STYLE.id()).asText(),
                defaults.path(AvatarAxis.HAIR_COLOR.id()).asText(),
                defaults.path(AvatarAxis.OUTFIT.id()).asText(),
                defaults.path(AvatarAxis.ACCESSORY.id()).asText());

        return new CatalogData(options, defaultAppearance);
    }

    public static CatalogData readData() {
        return fromManifest(readResource());
    }

    public record CatalogData(Map<AvatarAxis, Set<String>> options, AvatarAppearance defaultAppearance) {}
}
