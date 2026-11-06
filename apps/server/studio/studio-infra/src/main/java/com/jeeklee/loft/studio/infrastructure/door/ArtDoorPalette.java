package com.jeeklee.loft.studio.infrastructure.door;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jeeklee.loft.studio.application.port.DoorPalette;
import java.io.IOException;
import java.util.HashSet;
import java.util.Set;
import org.springframework.stereotype.Component;

@Component
class ArtDoorPalette implements DoorPalette {
    private final Set<Integer> colors = new HashSet<>();

    ArtDoorPalette() {
        try (var input = ArtDoorPalette.class.getResourceAsStream("/loft/art/palette.json")) {
            if (input == null) throw new IllegalStateException("Missing generated art palette");
            for (var swatch : new ObjectMapper().readTree(input)) {
                var rgb = swatch.path("rgb");
                colors.add((rgb.get(0).intValue() << 16)
                        | (rgb.get(1).intValue() << 8)
                        | rgb.get(2).intValue());
            }
        } catch (IOException e) {
            throw new IllegalStateException("Invalid art palette", e);
        }
    }

    public boolean contains(int rgb) {
        return colors.contains(rgb);
    }
}
