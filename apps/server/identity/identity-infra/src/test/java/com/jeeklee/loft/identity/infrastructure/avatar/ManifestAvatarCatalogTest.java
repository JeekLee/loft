package com.jeeklee.loft.identity.infrastructure.avatar;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jeeklee.loft.identity.domain.model.AvatarAppearance;
import com.jeeklee.loft.identity.domain.model.AvatarAxis;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class ManifestAvatarCatalogTest {

    private static final String MANIFEST = """
            {"version": 1,
             "axes": [
               {"id": "skin", "nameKey": "k", "options": [{"id": "tone-1"}, {"id": "tone-2"}]},
               {"id": "hairStyle", "options": [{"id": "bob"}]},
               {"id": "hairColor", "options": [{"id": "plum"}, {"id": "mint"}]},
               {"id": "outfit", "options": [{"id": "tee"}]},
               {"id": "accessory", "options": [{"id": "none"}, {"id": "cap"}]}
             ],
             "default": {"skin": "tone-2", "hairStyle": "bob", "hairColor": "plum", "outfit": "tee", "accessory": "none"},
             "layers": []}
            """;

    private static ManifestAvatarCatalog parse(String json) {
        return ManifestAvatarCatalog.parse(json.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void readsTheOptionsAndTheDefaultOfEveryAxis() {
        ManifestAvatarCatalog catalog = parse(MANIFEST);

        assertThat(catalog.hasOption(AvatarAxis.SKIN, "tone-2")).isTrue();
        assertThat(catalog.hasOption(AvatarAxis.ACCESSORY, "cap")).isTrue();
        assertThat(catalog.hasOption(AvatarAxis.SKIN, "cap"))
                .as("options are per axis")
                .isFalse();
        assertThat(catalog.hasOption(AvatarAxis.HAIR_STYLE, "short")).isFalse();
        assertThat(catalog.defaultAppearance()).isEqualTo(new AvatarAppearance("tone-2", "bob", "plum", "tee", "none"));
    }

    @Test
    void aMissingAxisFailsFast() {
        assertThatThrownBy(() -> parse(MANIFEST.replace("\"outfit\"", "\"shoes\"")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("outfit");
    }

    @Test
    void aDefaultOutsideTheOptionsFailsFast() {
        assertThatThrownBy(() -> parse(MANIFEST.replace("\"hairColor\": \"plum\"", "\"hairColor\": \"teal\"")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("hairColor");
    }

    @Test
    void malformedJsonFailsFast() {
        assertThatThrownBy(() -> parse("{")).isInstanceOf(IllegalStateException.class);
    }

    /** The build copies M2a's manifest onto this module's classpath (ruling R8); the real one must load. */
    @Test
    void theManifestCopiedByTheBuildLoads() throws Exception {
        try (InputStream copied = getClass().getClassLoader().getResourceAsStream(ManifestAvatarCatalog.RESOURCE)) {
            assertThat(copied)
                    .as(ManifestAvatarCatalog.RESOURCE + " on the classpath")
                    .isNotNull();
        }

        ManifestAvatarCatalog catalog = new ManifestAvatarCatalog();

        AvatarAppearance defaults = catalog.defaultAppearance();
        for (AvatarAxis axis : AvatarAxis.values()) {
            assertThat(catalog.hasOption(axis, defaults.option(axis))).isTrue();
        }
        assertThat(catalog.hasOption(AvatarAxis.HAIR_STYLE, "ponytail")).isTrue();
    }
}
