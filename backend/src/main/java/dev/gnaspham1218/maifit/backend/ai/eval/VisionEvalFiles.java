package dev.gnaspham1218.maifit.backend.ai.eval;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Reads the CSV files of tools/vision-eval. A mistake in a file stops the run with the line number. */
public final class VisionEvalFiles {

    private VisionEvalFiles() {
    }

    public static List<VisionEvalPhoto> photos(String csv) {
        return rows("photos.csv", csv).stream().map(r -> new VisionEvalPhoto(r.get("photo"), r.get("split"),
                r.bool("has_utensil"), r.integer("crop_y"), box(r))).toList();
    }

    public static List<VisionEvalLabel> labels(String csv) {
        return rows("labels.csv", csv).stream().map(r -> new VisionEvalLabel(r.get("photo"),
                Arrays.stream(r.get("food").split(" \\+ ")).map(String::strip).sorted().toList(),
                r.number("grams"), r.bool("includes_bone"))).toList();
    }

    /** food -> other names that also count as right, e.g. "Cá nục" -> "Cá thu" (names separated by ";"). */
    public static Map<String, Set<String>> acceptedNames(String csv) {
        Map<String, Set<String>> accepted = new HashMap<>();
        for (Row row : rows("accepted_names.csv", csv)) {
            Set<String> names = new LinkedHashSet<>();
            for (String name : row.get("accepted").split(";")) {
                if (!name.isBlank()) names.add(name.strip());
            }
            accepted.put(row.get("food"), names);
        }
        return accepted;
    }

    private static VisionEvalPhoto.Box box(Row row) {
        String mask = row.get("mask"); // "x y width height", empty = nothing to hide
        if (mask.isEmpty()) return null;
        String[] n = mask.split(" ");
        if (n.length != 4) throw row.error("mask must be \"x y width height\"");
        try {
            return new VisionEvalPhoto.Box(Integer.parseInt(n[0]), Integer.parseInt(n[1]),
                    Integer.parseInt(n[2]), Integer.parseInt(n[3]));
        } catch (NumberFormatException e) {
            throw row.error("mask must be \"x y width height\"");
        }
    }

    private record Row(String file, int line, Map<String, String> values) {

        String get(String column) {
            String value = values.get(column);
            if (value == null) throw error("missing column " + column);
            return value;
        }

        boolean bool(String column) {
            return switch (get(column)) {
                case "true" -> true;
                case "false" -> false;
                default -> throw error(column + " must be true or false");
            };
        }

        double number(String column) {
            try {
                double value = Double.parseDouble(get(column));
                if (value > 0 && !Double.isInfinite(value)) return value;
            } catch (NumberFormatException e) {
                // reported below
            }
            throw error(column + " must be a number above 0");
        }

        int integer(String column) {
            try {
                return Integer.parseInt(get(column));
            } catch (NumberFormatException e) {
                throw error(column + " must be a whole number");
            }
        }

        IllegalArgumentException error(String problem) {
            return new IllegalArgumentException(file + " line " + line + ": " + problem);
        }
    }

    private static List<Row> rows(String file, String csv) {
        // Excel may save UTF-8 files with an invisible mark at the start
        List<String> lines = (csv.startsWith("﻿") ? csv.substring(1) : csv).lines().toList();
        List<String> header = lines.isEmpty() ? List.of() : cells(lines.getFirst());
        List<Row> rows = new ArrayList<>();
        for (int i = 1; i < lines.size(); i++) {
            if (lines.get(i).isBlank()) continue;
            List<String> cells = cells(lines.get(i));
            if (cells.size() != header.size()) {
                throw new IllegalArgumentException(file + " line " + (i + 1) + ": expected " + header.size()
                        + " columns, found " + cells.size());
            }
            Map<String, String> values = new LinkedHashMap<>();
            for (int c = 0; c < cells.size(); c++) values.put(header.get(c), cells.get(c).strip());
            rows.add(new Row(file, i + 1, values));
        }
        return rows;
    }

    /** One CSV line; a value with a comma is in double quotes, "" inside it is a quote. */
    static List<String> cells(String line) {
        List<String> cells = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '"') {
                if (quoted && i + 1 < line.length() && line.charAt(i + 1) == '"') {
                    cell.append('"');
                    i++;
                } else {
                    quoted = !quoted;
                }
            } else if (c == ',' && !quoted) {
                cells.add(cell.toString());
                cell.setLength(0);
            } else {
                cell.append(c);
            }
        }
        cells.add(cell.toString());
        return cells;
    }
}
