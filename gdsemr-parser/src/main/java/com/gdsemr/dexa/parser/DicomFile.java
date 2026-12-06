package com.gdsemr.dexa.parser;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * Minimal reader for uncompressed DICOM Part 10 files (Implicit or Explicit VR Little Endian).
 * Only top-level elements are kept; sequence contents are skipped.
 */
final class DicomFile {

    static final int TRANSFER_SYNTAX = 0x00020010;
    static final int ROWS = 0x00280010;
    static final int COLUMNS = 0x00280011;
    static final int SAMPLES_PER_PIXEL = 0x00280002;
    static final int PLANAR_CONFIGURATION = 0x00280006;
    static final int BITS_ALLOCATED = 0x00280100;
    static final int PIXEL_DATA = 0x7FE00010;
    static final int SPECIFIC_CHARACTER_SET = 0x00080005;

    private static final String IMPLICIT_VR_LE = "1.2.840.10008.1.2";
    private static final String EXPLICIT_VR_LE = "1.2.840.10008.1.2.1";
    private static final int ITEM = 0xFFFEE000;
    private static final int ITEM_DELIMITER = 0xFFFEE00D;
    private static final int SEQUENCE_DELIMITER = 0xFFFEE0DD;
    private static final long UNDEFINED_LENGTH = 0xFFFFFFFFL;
    private static final Set<String> LONG_VRS = Set.of("OB", "OD", "OF", "OL", "OW", "SQ", "UC", "UN", "UR", "UT");
    private static final String DEFAULT_CHARSET = "MS949";

    private final ByteBuffer buf;
    private final Map<Integer, byte[]> elements = new HashMap<>();
    private boolean explicitVr = true;

    private DicomFile(byte[] data) {
        this.buf = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
    }

    static boolean isDicom(File file) throws IOException {
        if (file.length() < 132) return false;
        try (RandomAccessFile raf = new RandomAccessFile(file, "r")) {
            byte[] magic = new byte[4];
            raf.seek(128);
            raf.readFully(magic);
            return new String(magic, StandardCharsets.US_ASCII).equals("DICM");
        }
    }

    static DicomFile read(File file) throws IOException {
        if (!isDicom(file)) throw new IOException("Not a DICOM Part 10 file: " + file);
        DicomFile dicom = new DicomFile(Files.readAllBytes(file.toPath()));
        dicom.parse();
        return dicom;
    }

    String string(int tag) {
        byte[] v = elements.get(tag);
        if (v == null) return null;
        String text = new String(v, charset()).replace("\0", "").strip();
        return text.isEmpty() ? null : text;
    }

    int rows() {
        return unsignedShort(ROWS);
    }

    int columns() {
        return unsignedShort(COLUMNS);
    }

    int samplesPerPixel() {
        return unsignedShort(SAMPLES_PER_PIXEL);
    }

    int bitsAllocated() {
        return unsignedShort(BITS_ALLOCATED);
    }

    int planarConfiguration() {
        return unsignedShort(PLANAR_CONFIGURATION);
    }

    byte[] pixelData() {
        byte[] px = elements.get(PIXEL_DATA);
        if (px == null) throw new IllegalStateException("Pixel data missing");
        return px;
    }

    private int unsignedShort(int tag) {
        byte[] v = elements.get(tag);
        if (v == null || v.length < 2) throw new IllegalStateException("Missing DICOM element " + Integer.toHexString(tag));
        return (v[0] & 0xFF) | ((v[1] & 0xFF) << 8);
    }

    private Charset charset() {
        // Specific Character Set itself is always ASCII; decoding it via string() would recurse forever.
        byte[] raw = elements.get(SPECIFIC_CHARACTER_SET);
        String name = raw == null ? "" : new String(raw, StandardCharsets.US_ASCII).replace("\0", "").strip();
        if (name.isEmpty()) return Charset.forName(DEFAULT_CHARSET);
        return switch (name) {
            case "ISO_IR 192" -> StandardCharsets.UTF_8;
            case "ISO_IR 100" -> StandardCharsets.ISO_8859_1;
            default -> Charset.forName(DEFAULT_CHARSET);
        };
    }

    private void parse() {
        buf.position(132);
        while (buf.remaining() >= 8 && (buf.getShort(buf.position()) & 0xFFFF) == 0x0002) {
            Header h = readHeader();
            byte[] v = new byte[(int) h.length()];
            buf.get(v);
            elements.put(h.tag(), v);
        }

        String syntax = string(TRANSFER_SYNTAX);
        if (IMPLICIT_VR_LE.equals(syntax)) {
            explicitVr = false;
        } else if (EXPLICIT_VR_LE.equals(syntax)) {
            explicitVr = true;
        } else {
            throw new UnsupportedOperationException("Unsupported DICOM transfer syntax: " + syntax);
        }

        parseDataset(elements, 0, buf.limit());
    }

    private record Header(int tag, long length) {}

    private Header readHeader() {
        int group = buf.getShort() & 0xFFFF;
        int elem = buf.getShort() & 0xFFFF;
        int tag = (group << 16) | elem;
        if (group == 0xFFFE) {
            return new Header(tag, buf.getInt() & 0xFFFFFFFFL);
        }
        if (explicitVr) {
            String vr = new String(new byte[]{buf.get(), buf.get()}, StandardCharsets.US_ASCII);
            if (LONG_VRS.contains(vr)) {
                buf.position(buf.position() + 2);
                return new Header(tag, buf.getInt() & 0xFFFFFFFFL);
            }
            return new Header(tag, buf.getShort() & 0xFFFF);
        }
        return new Header(tag, buf.getInt() & 0xFFFFFFFFL);
    }

    private void parseDataset(Map<Integer, byte[]> store, int depth, int end) {
        while (buf.position() < end && buf.remaining() >= 8) {
            Header h = readHeader();
            if (h.tag() == ITEM_DELIMITER || h.tag() == SEQUENCE_DELIMITER) return;
            if (h.tag() == ITEM) continue;
            if (h.length() == UNDEFINED_LENGTH) {
                parseSequence(depth + 1);
                continue;
            }
            byte[] v = new byte[(int) h.length()];
            buf.get(v);
            if (depth == 0) store.put(h.tag(), v);
        }
    }

    private void parseSequence(int depth) {
        Map<Integer, byte[]> scratch = new HashMap<>();
        while (buf.remaining() >= 8) {
            Header h = readHeader();
            if (h.tag() == SEQUENCE_DELIMITER) return;
            if (h.tag() != ITEM) return;
            if (h.length() == UNDEFINED_LENGTH) {
                parseDataset(scratch, depth, Integer.MAX_VALUE);
            } else {
                int itemEnd = buf.position() + (int) h.length();
                parseDataset(scratch, depth, itemEnd);
                buf.position(itemEnd);
            }
        }
    }
}
