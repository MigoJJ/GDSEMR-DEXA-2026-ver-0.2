package com.gdsemr.dexa.parser;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Builds a synthetic GE Lunar DPX secondary-capture DICOM for tests. Nothing here comes from a real
 * patient: the header is fictional and the table cells are drawn from the parser's own glyph library at
 * the table positions of the verified layout (852x1100, "All sites", 13.60.033).
 *
 * <p>This proves the extraction pipeline (DICOM decoding, ink mask, bands, tokens, glyph search, cell
 * validation) end to end. It does not prove the glyph library matches the real device font; that still
 * needs the local samples under {@code GDSEMR_SAMPLE_DIR}.
 *
 * <p>Cell text uses the glyph characters {@code 0-9 . -}. Two special cell values exist:
 * {@link #UNREADABLE} draws a blob no glyph combination can rebuild, and a lone {@code "-"} is a
 * printed dash (no value).
 */
public final class SyntheticLunarReport {

    /** Cell value that draws ink the glyph library cannot reconstruct. */
    public static final String UNREADABLE = "?";

    public static final String PATIENT_ID = "SYN-0001";
    public static final String PATIENT_NAME = "가상환자";
    public static final String HOSPITAL = "테스트의원";

    public static final int ROWS = 1100;
    public static final int COLS = 852;

    private static final int BOX_X = 446;
    private static final int SPINE_TOP = 252;
    private static final int FEMUR_TOP = 472;
    private static final int ROW_PITCH = 12;
    private static final int GLYPH_HEIGHT = 8;
    private static final int LABEL_X = 450;
    private static final int[] CELL_X = {500, 560, 610, 660, 710};

    private static final List<String> SPINE_LABELS = List.of(
            "L1", "L2", "L3", "L4", "L1-L2", "L1-L3", "L1-L4", "L2-L3", "L2-L4", "L3-L4");
    private static final List<String> FEMUR_LABELS = List.of("Neck", "Wards", "Troch", "Shaft", "Total");

    /**
     * Default table: a fictional 72-year-old man. Combination BMDs are the mean of their vertebrae and
     * every T/Z sign agrees with its YA%/AM%. Cells: BMD, YA%, T, AM%, Z.
     */
    public static Map<String, List<String>> defaultRows() {
        Map<String, List<String>> r = new LinkedHashMap<>();
        r.put("L1", List.of("0.900", "79", "-1.9", "95", "-0.4"));
        r.put("L2", List.of("0.850", "73", "-2.6", "88", "-1.0"));
        r.put("L3", List.of("0.950", "78", "-2.1", "94", "-0.5"));
        r.put("L4", List.of("1.000", "81", "-1.8", "99", "-0.1"));
        r.put("L1-L2", List.of("0.875", "76", "-2.3", "92", "-0.7"));
        r.put("L1-L3", List.of("0.900", "77", "-2.2", "92", "-0.6"));
        r.put("L1-L4", List.of("0.925", "78", "-2.1", "94", "-0.5"));
        r.put("L2-L3", List.of("0.900", "75", "-2.4", "91", "-0.8"));
        r.put("L2-L4", List.of("0.933", "77", "-2.2", "93", "-0.5"));
        r.put("L3-L4", List.of("0.975", "80", "-2.0", "100", "0.0"));
        r.put("Neck", List.of("0.640", "65", "-2.7", "82", "-1.2"));
        r.put("Wards", List.of("0.410", "48", "-3.3", "75", "-1.1"));
        r.put("Troch", List.of("0.600", "85", "-1.1", "103", "0.2"));
        r.put("Shaft", List.of("0.810", "-", "-", "-", "-"));
        r.put("Total", List.of("0.720", "73", "-2.2", "89", "-0.8"));
        return r;
    }

    private final Map<String, List<String>> rows = defaultRows();
    private final Map<Integer, String> header = new TreeMap<>();

    private SyntheticLunarReport() {
        header.put(0x00080005, "ISO_IR 192");
        header.put(0x00080020, "20261116");
        header.put(0x00080030, "093000");
        header.put(0x00080070, "GE Healthcare");
        header.put(0x00080080, HOSPITAL);
        header.put(0x00081090, "Lunar DPX");
        header.put(0x00100010, PATIENT_NAME);
        header.put(0x00100020, PATIENT_ID);
        header.put(0x00100030, "19540301");
        header.put(0x00100040, "M");
        header.put(0x00101010, "072Y");
        header.put(0x00101020, "1.68");
        header.put(0x00101030, "65");
        header.put(0x00181020, "13.60.033");
        header.put(0x00181030, "All sites");
    }

    public static SyntheticLunarReport standard() {
        return new SyntheticLunarReport();
    }

    /** Replaces every cell of one row. The list may have any length, to model a row with missing or extra cells. */
    public SyntheticLunarReport row(String label, String... cells) {
        requireLabel(label);
        rows.put(label, List.of(cells));
        return this;
    }

    /** Replaces one cell (0 = BMD, 1 = YA%, 2 = T, 3 = AM%, 4 = Z). */
    public SyntheticLunarReport cell(String label, int index, String text) {
        requireLabel(label);
        List<String> cells = new ArrayList<>(rows.get(label));
        cells.set(index, text);
        rows.put(label, cells);
        return this;
    }

    /** Sets a DICOM header string (for example software version 0x00181020 or protocol 0x00181030). */
    public SyntheticLunarReport tag(int tag, String value) {
        if (value == null) header.remove(tag); else header.put(tag, value);
        return this;
    }

    public File writeTo(File dir, String name) throws IOException {
        File out = new File(dir, name);
        Files.write(out.toPath(), toDicomBytes());
        return out;
    }

    public File writeTemp() throws IOException {
        File out = File.createTempFile("synthetic_lunar_", ".dcm");
        out.deleteOnExit();
        Files.write(out.toPath(), toDicomBytes());
        return out;
    }

    public byte[] toDicomBytes() throws IOException {
        return encode(renderPixels());
    }

    // ---- rendering --------------------------------------------------------------------------------

    private byte[] renderPixels() throws IOException {
        Map<Character, boolean[][]> glyphs = loadGlyphs();
        byte[] px = new byte[ROWS * COLS * 3];
        java.util.Arrays.fill(px, (byte) 0xFF);

        drawTable(px, glyphs, SPINE_TOP, SPINE_LABELS);
        drawTable(px, glyphs, FEMUR_TOP, FEMUR_LABELS);
        return px;
    }

    private void drawTable(byte[] px, Map<Character, boolean[][]> glyphs, int top, List<String> labels) {
        // Column header band above the rows; the parser must take only the last N bands.
        for (int x : CELL_X) rect(px, x, top, 20, GLYPH_HEIGHT, false);
        int y = top + ROW_PITCH;
        for (String label : labels) {
            rect(px, LABEL_X, y, 4 + 3 * label.length(), GLYPH_HEIGHT, false);
            List<String> cells = rows.get(label);
            for (int i = 0; i < cells.size(); i++) {
                int x = i < CELL_X.length ? CELL_X[i] : CELL_X[CELL_X.length - 1] + 50 * (i - CELL_X.length + 1);
                drawText(px, glyphs, cells.get(i), x, y);
            }
            y += ROW_PITCH;
        }
    }

    private static void drawText(byte[] px, Map<Character, boolean[][]> glyphs, String text, int x, int top) {
        if (UNREADABLE.equals(text)) {
            rect(px, x, top, 6, GLYPH_HEIGHT, true);
            return;
        }
        for (char c : text.toCharArray()) {
            boolean[][] g = glyphs.get(c);
            if (g == null) throw new IllegalArgumentException("No glyph for '" + c + "' in " + text);
            int dy = switch (c) {
                case '.' -> GLYPH_HEIGHT - 1;
                case '-' -> 3;
                default -> GLYPH_HEIGHT - g.length;
            };
            for (int gy = 0; gy < g.length; gy++) {
                for (int gx = 0; gx < g[0].length; gx++) {
                    if (g[gy][gx]) ink(px, x + gx, top + dy + gy);
                }
            }
            x += g[0].length + 1;
        }
    }

    /** Outline (labels, headers) or solid block (unreadable cell). */
    private static void rect(byte[] px, int x, int y, int w, int h, boolean solid) {
        for (int yy = y; yy < y + h; yy++) {
            for (int xx = x; xx < x + w; xx++) {
                boolean edge = yy == y || yy == y + h - 1 || xx == x || xx == x + w - 1;
                if (solid || edge) ink(px, xx, yy);
            }
        }
    }

    private static void ink(byte[] px, int x, int y) {
        int i = (y * COLS + x) * 3;
        px[i] = 0;
        px[i + 1] = 0;
        px[i + 2] = 0;
    }

    private static Map<Character, boolean[][]> loadGlyphs() throws IOException {
        try (InputStream in = SyntheticLunarReport.class.getResourceAsStream("/lunar-dpx-13.60.glyphs")) {
            if (in == null) throw new IllegalStateException("glyph library not on classpath");
            Map<Character, boolean[][]> out = new HashMap<>();
            for (GlyphTableReader.Glyph g : GlyphTableReader.parseGlyphs(new String(in.readAllBytes(), StandardCharsets.UTF_8))) {
                out.put(g.ch(), g.bits());
            }
            return out;
        }
    }

    private static void requireLabel(String label) {
        if (!SPINE_LABELS.contains(label) && !FEMUR_LABELS.contains(label)) {
            throw new IllegalArgumentException("Unknown row label: " + label);
        }
    }

    // ---- DICOM encoding (Explicit VR Little Endian) -----------------------------------------------

    private static final Map<Integer, String> VR = Map.ofEntries(
            Map.entry(0x00080005, "CS"), Map.entry(0x00080020, "DA"), Map.entry(0x00080030, "TM"),
            Map.entry(0x00080070, "LO"), Map.entry(0x00080080, "LO"), Map.entry(0x00081090, "LO"),
            Map.entry(0x00100010, "PN"), Map.entry(0x00100020, "LO"), Map.entry(0x00100030, "DA"),
            Map.entry(0x00100040, "CS"), Map.entry(0x00101010, "AS"), Map.entry(0x00101020, "DS"),
            Map.entry(0x00101030, "DS"), Map.entry(0x00181020, "LO"), Map.entry(0x00181030, "LO"));

    private byte[] encode(byte[] pixels) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(new byte[128]);
        out.write("DICM".getBytes(StandardCharsets.US_ASCII));
        element(out, 0x00020010, "UI", padded("1.2.840.10008.1.2.1", (byte) 0));

        for (Map.Entry<Integer, String> e : header.entrySet()) {
            String vr = VR.getOrDefault(e.getKey(), "LO");
            element(out, e.getKey(), vr, padded(e.getValue(), (byte) ' '));
        }
        element(out, 0x00280002, "US", u16(3));
        element(out, 0x00280006, "US", u16(0));
        element(out, 0x00280010, "US", u16(ROWS));
        element(out, 0x00280011, "US", u16(COLS));
        element(out, 0x00280100, "US", u16(8));
        element(out, 0x7FE00010, "OB", pixels);
        return out.toByteArray();
    }

    private static void element(ByteArrayOutputStream out, int tag, String vr, byte[] value) throws IOException {
        boolean longForm = vr.equals("OB");
        ByteBuffer b = ByteBuffer.allocate(longForm ? 12 : 8).order(ByteOrder.LITTLE_ENDIAN);
        b.putShort((short) (tag >>> 16)).putShort((short) tag);
        b.put(vr.getBytes(StandardCharsets.US_ASCII));
        if (longForm) b.putShort((short) 0).putInt(value.length); else b.putShort((short) value.length);
        out.write(b.array());
        out.write(value);
    }

    private static byte[] padded(String s, byte pad) {
        byte[] raw = s.getBytes(StandardCharsets.UTF_8);
        if (raw.length % 2 == 0) return raw;
        byte[] even = java.util.Arrays.copyOf(raw, raw.length + 1);
        even[raw.length] = pad;
        return even;
    }

    private static byte[] u16(int v) {
        return new byte[]{(byte) v, (byte) (v >>> 8)};
    }
}
