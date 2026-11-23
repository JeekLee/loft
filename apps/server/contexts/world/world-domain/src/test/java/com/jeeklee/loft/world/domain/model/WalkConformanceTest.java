package com.jeeklee.loft.world.domain.model;

import com.jeeklee.loft.world.domain.model.common.WorldPoint;
import com.jeeklee.loft.world.domain.model.floor.Area;
import com.jeeklee.loft.world.domain.model.floor.Cell;
import com.jeeklee.loft.world.domain.model.floor.FloorId;
import com.jeeklee.loft.world.domain.model.floor.FloorInfo;
import com.jeeklee.loft.world.domain.model.floor.FloorMap;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The walk model of {@link FloorMap} matches the art track's conformance vectors ({@code maps/conformance/*.walk.json},
 * R22): from the vector's own collision rects it derives the same blocked cells and blocked steps. The real map
 * loading (.tmj → FloorMap) is asserted end to end by the realtime adapter's loader; the vector format is read here
 * by a tiny test-only reader (rects as {@code [x0, y0, x1, y1]}, blocked cells and steps as nested arrays).
 */
class WalkConformanceTest {

    static Stream<Path> vectors() throws IOException {
        Path dir = Path.of("").toAbsolutePath();
        while (dir != null && !Files.isDirectory(dir.resolve("maps/conformance"))) {
            dir = dir.getParent();
        }
        assertThat(dir).as("maps/conformance above the working directory").isNotNull();
        List<Path> files = new ArrayList<>();
        try (Stream<Path> listing = Files.list(dir.resolve("maps/conformance"))) {
            listing.filter(p -> p.toString().endsWith(".walk.json")).sorted().forEach(files::add);
        }
        assertThat(files).isNotEmpty();
        return files.stream();
    }

    @ParameterizedTest
    @MethodSource("vectors")
    void derivesTheSameBlockedCellsAndSteps(Path vector) throws IOException {
        String json = Files.readString(vector);
        int width = intField(json, "width");
        int height = intField(json, "height");
        int tile = intField(json, "tile");
        List<Area> rects = new ArrayList<>();
        for (int[] r : intArrays(arrayField(json, "collision"))) {
            rects.add(new Area(r[0], r[1], r[2] - r[0], r[3] - r[1])); // [x0, y0, x1, y1]
        }
        FloorMap map = new FloorMap(
                new FloorInfo(new FloorId("x"), 1, "x"),
                width,
                height,
                tile,
                rects,
                List.of(new WorldPoint(0, 0)),
                List.of(),
                List.of(),
                List.of(),
                0);

        Set<Cell> expectedCells = new LinkedHashSet<>();
        for (int[] c : intArrays(arrayField(json, "blockedCells"))) {
            expectedCells.add(new Cell(c[0], c[1]));
        }
        assertThat(map.blockedCells())
                .as("blockedCells of %s", vector.getFileName())
                .isEqualTo(expectedCells);

        Set<List<Cell>> expectedSteps = new LinkedHashSet<>();
        for (int[] s : intArrays(arrayField(json, "blockedSteps"))) {
            expectedSteps.add(List.of(new Cell(s[0], s[1]), new Cell(s[2], s[3])));
        }
        Set<List<Cell>> steps = new LinkedHashSet<>();
        for (int row = 0; row < height; row++) {
            for (int column = 0; column < width; column++) {
                Cell a = new Cell(column, row);
                for (Cell b : List.of(new Cell(column + 1, row), new Cell(column, row + 1))) {
                    if (!map.isBlocked(a) && !map.isBlocked(b) && map.isStepBlocked(a, b)) {
                        steps.add(List.of(a, b));
                    }
                }
            }
        }
        assertThat(steps).as("blockedSteps of %s", vector.getFileName()).isEqualTo(expectedSteps);
    }

    // --- minimal reader for the vector's flat shape (numbers and nested number arrays only)

    private static int intField(String json, String name) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\"" + name + "\"\\s*:\\s*(-?\\d+)")
                .matcher(json);
        assertThat(m.find()).as(name).isTrue();
        return Integer.parseInt(m.group(1));
    }

    /** The text of the array value of {@code name}, brackets included. */
    private static String arrayField(String json, String name) {
        int key = json.indexOf("\"" + name + "\"");
        assertThat(key).as(name).isNotNegative();
        int start = json.indexOf('[', key);
        int depth = 0;
        for (int i = start; i < json.length(); i++) {
            char ch = json.charAt(i);
            if (ch == '[') {
                depth++;
            } else if (ch == ']' && --depth == 0) {
                return json.substring(start, i + 1);
            }
        }
        throw new AssertionError("unterminated " + name);
    }

    /** Each innermost bracket group's numbers, flattened per outer element ([[a,b],[c,d]] → {a,b,c,d}). */
    private static List<int[]> intArrays(String array) {
        List<int[]> out = new ArrayList<>();
        String inner = array.substring(1, array.length() - 1).trim();
        int depth = 0;
        int start = -1;
        for (int i = 0; i < inner.length(); i++) {
            char ch = inner.charAt(i);
            if (ch == '[') {
                if (depth++ == 0) {
                    start = i;
                }
            } else if (ch == ']' && --depth == 0) {
                String element = inner.substring(start, i + 1).replaceAll("[\\[\\]\\s]", "");
                out.add(java.util.Arrays.stream(element.split(","))
                        .mapToInt(Integer::parseInt)
                        .toArray());
            }
        }
        return out;
    }
}
