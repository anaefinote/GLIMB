package com.glmb.convert;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * A Processing sketch folder: its .pde tabs in Processing's order (the tab named after the folder
 * first, then the others alphabetically) and its data/ folder. Knows which tab and line every line
 * of the joined code came from.
 */
public final class SketchSource {

    public record Tab(String name, String text) {
    }

    private final Path folder;
    private final String name;
    private final List<Tab> tabs;
    private final int[] tabOfLine;     // joined line (0-based) -> tab index
    private final int[] lineInTab;     // joined line (0-based) -> line in that tab (1-based)
    private final String joined;

    private SketchSource(Path folder, String name, List<Tab> tabs) {
        this.folder = folder;
        this.name = name;
        this.tabs = List.copyOf(tabs);
        StringBuilder b = new StringBuilder();
        List<int[]> map = new ArrayList<>();
        for (int t = 0; t < tabs.size(); t++) {
            String text = tabs.get(t).text().replace("\r\n", "\n").replace('\r', '\n');
            if (!text.endsWith("\n")) {
                text += "\n";
            }
            String[] lines = text.split("\n", -1);
            for (int l = 0; l < lines.length - 1; l++) {
                map.add(new int[] { t, l + 1 });
            }
            b.append(text);
        }
        joined = b.toString();
        tabOfLine = new int[map.size()];
        lineInTab = new int[map.size()];
        for (int i = 0; i < map.size(); i++) {
            tabOfLine[i] = map.get(i)[0];
            lineInTab[i] = map.get(i)[1];
        }
    }

    /** Reads a sketch folder (or the folder of a given .pde file). */
    public static SketchSource read(Path path) throws IOException {
        if (!Files.exists(path)) {
            throw new IOException("Sketch folder not found: " + path.toAbsolutePath()
                    + " (check the path; a sketch folder holds the .pde files)");
        }
        Path folder = Files.isDirectory(path) ? path : path.getParent();
        String name = folder.getFileName().toString();
        List<Path> pdes;
        try (Stream<Path> s = Files.list(folder)) {
            pdes = s.filter(p -> p.getFileName().toString().endsWith(".pde")).sorted().toList();
        }
        if (pdes.isEmpty()) {
            throw new IOException("No .pde files in " + folder);
        }
        List<Tab> tabs = new ArrayList<>();
        Path main = folder.resolve(name + ".pde");
        if (Files.exists(main)) {
            tabs.add(new Tab(name, Files.readString(main, StandardCharsets.UTF_8)));
        }
        for (Path p : pdes) {
            if (!p.equals(main)) {
                String n = p.getFileName().toString();
                tabs.add(new Tab(n.substring(0, n.length() - 4), Files.readString(p, StandardCharsets.UTF_8)));
            }
        }
        return new SketchSource(folder, name, tabs);
    }

    /** A sketch from text (tests). */
    public static SketchSource of(String name, String... tabTexts) {
        List<Tab> tabs = new ArrayList<>();
        for (int i = 0; i < tabTexts.length; i++) {
            tabs.add(new Tab(i == 0 ? name : name + "_tab" + i, tabTexts[i]));
        }
        return new SketchSource(null, name, tabs);
    }

    public Path folder() {
        return folder;
    }

    public String name() {
        return name;
    }

    /** A legal Java class name for the sketch. */
    public String className() {
        StringBuilder b = new StringBuilder();
        for (char c : name.toCharArray()) {
            b.append(Character.isJavaIdentifierPart(c) ? c : '_');
        }
        if (b.length() == 0 || !Character.isJavaIdentifierStart(b.charAt(0))) {
            b.insert(0, "Sketch_");
        }
        return b.toString();
    }

    public List<Tab> tabs() {
        return tabs;
    }

    /** All tabs joined, one newline-terminated block per tab. */
    public String joined() {
        return joined;
    }

    public int lineCount() {
        return tabOfLine.length;
    }

    /** "TabName:line" for a 1-based line of the joined code. */
    public String where(int joinedLine) {
        int i = Math.max(0, Math.min(tabOfLine.length - 1, joinedLine - 1));
        return tabs.get(tabOfLine[i]).name() + ":" + lineInTab[i];
    }

    public String tabName(int joinedLine) {
        int i = Math.max(0, Math.min(tabOfLine.length - 1, joinedLine - 1));
        return tabs.get(tabOfLine[i]).name();
    }

    public int lineInTab(int joinedLine) {
        int i = Math.max(0, Math.min(tabOfLine.length - 1, joinedLine - 1));
        return lineInTab[i];
    }
}
