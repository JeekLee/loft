package com.jeeklee.loft.identity.infrastructure.avatar;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jeeklee.loft.identity.application.port.AvatarCatalog;
import com.jeeklee.loft.identity.domain.model.AvatarAppearance;
import com.jeeklee.loft.identity.domain.model.AvatarAxis;
import java.io.IOException;
import java.io.InputStream;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * {@link AvatarCatalog} over M2a's {@code avatar-manifest.json} ({@code packages/art/README.md}): the option ids of
 * each axis ({@code axes[].options[].id}) and the {@code default} look. The build copies the web's
 * {@code apps/web/public/assets/art/avatar/avatar-manifest.json} to {@value #RESOURCE} on this module's classpath
 * (ruling R8; see {@code identity-infra/build.gradle.kts}), so the server and the web read the same file and no id is
 * listed by hand. Loaded once at startup; a missing or inconsistent manifest fails the startup.
 */
@Component
class ManifestAvatarCatalog implements AvatarCatalog {

    static final String RESOURCE = "loft/avatar/avatar-manifest.json";

    private final Map<AvatarAxis, Set<String>> options;
    private final AvatarAppearance defaultAppearance;

    ManifestAvatarCatalog() {
        this(readResource());
    }

    private ManifestAvatarCatalog(JsonNode manifest) {
        Map<AvatarAxis, Set<String>> byAxis = new EnumMap<>(AvatarAxis.class);
        for (JsonNode axis : manifest.path("axes")) {
            for (AvatarAxis known : AvatarAxis.values()) {
                if (known.id().equals(axis.path("id").asText())) {
                    Set<String> ids = new HashSet<>();
                    for (JsonNode option : axis.path("options")) {
                        ids.add(option.path("id").asText());
                    }
                    ids.remove("");
                    byAxis.put(known, Set.copyOf(ids));
                }
            }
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
        this.options = Map.copyOf(byAxis);
        this.defaultAppearance = new AvatarAppearance(
                defaults.path(AvatarAxis.SKIN.id()).asText(),
                defaults.path(AvatarAxis.HAIR_STYLE.id()).asText(),
                defaults.path(AvatarAxis.HAIR_COLOR.id()).asText(),
                defaults.path(AvatarAxis.OUTFIT.id()).asText(),
                defaults.path(AvatarAxis.ACCESSORY.id()).asText());
    }

    /** A catalog from manifest bytes (tests). */
    static ManifestAvatarCatalog parse(byte[] json) {
        try {
            return new ManifestAvatarCatalog(new ObjectMapper().readTree(json));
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
        return options.getOrDefault(axis, Set.of()).contains(id);
    }

    @Override
    public AvatarAppearance defaultAppearance() {
        return defaultAppearance;
    }
}
