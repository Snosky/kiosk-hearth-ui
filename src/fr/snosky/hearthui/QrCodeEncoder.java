// SPDX-License-Identifier: Apache-2.0
package fr.snosky.hearthui;

import java.nio.charset.StandardCharsets;

/**
 * Pure-Java, offline ISO/IEC 18004 QR Code encoder (Byte mode, Error Correction Level M, Versions 1–14).
 *
 * <p>Supports UTF-8 payloads up to 362 bytes — sufficient for URLs, plain text, Wi-Fi credentials,
 * and vCard 3.0 contacts with zero external dependencies.
 */
public final class QrCodeEncoder {
    /** Immutable QR matrix where {@code true} represents a dark module. */
    public static final class QrMatrix {
        public final int version;
        public final int size;
        public final int mask;
        private final boolean[] modules;

        QrMatrix(int version, int size, int mask, boolean[] modules) {
            this.version = version;
            this.size = size;
            this.mask = mask;
            this.modules = modules;
        }

        public boolean isDark(int x, int y) {
            if (x < 0 || y < 0 || x >= size || y >= size) return false;
            return modules[y * size + x];
        }
    }

    // Error correction level M (bits: 00).
    private static final int ECC_FORMAT_BITS_M = 0;

    // Total data codewords for ECC Level M, index = version (1..14).
    private static final int[] TOTAL_DATA_CODEWORDS_M = {
        0,   // unused
        16,  // v1
        28,  // v2
        44,  // v3
        64,  // v4
        86,  // v5
        108, // v6
        124, // v7
        154, // v8
        182, // v9
        216, // v10
        254, // v11
        290, // v12
        334, // v13
        365, // v14
    };

    // ECC codewords per block for ECC Level M, index = version (1..14).
    private static final int[] ECC_PER_BLOCK_M = {
        0,  // unused
        10, // v1
        16, // v2
        26, // v3
        18, // v4
        24, // v5
        16, // v6
        18, // v7
        22, // v8
        22, // v9
        26, // v10
        30, // v11
        22, // v12
        22, // v13
        24, // v14
    };

    // Number of RS blocks for ECC Level M, index = version (1..14).
    private static final int[] NUM_BLOCKS_M = {
        0,  // unused
        1,  // v1
        1,  // v2
        1,  // v3
        2,  // v4
        2,  // v5
        4,  // v6
        4,  // v7
        4,  // v8
        5,  // v9
        5,  // v10
        5,  // v11
        8,  // v12
        9,  // v13
        9,  // v14
    };

    // Maximum UTF-8 byte capacity for Byte mode at ECC Level M (derived from total data codewords).
    private static final int MAX_VERSION = 14;

    private QrCodeEncoder() {}

    /**
     * Encodes {@code text} as UTF-8 into a QR matrix using ECC Level M.
     *
     * @throws IllegalArgumentException if {@code text} is empty or exceeds Version 14 capacity (362 bytes).
     */
    public static QrMatrix encode(String text) {
        if (text == null || text.isEmpty()) {
            throw new IllegalArgumentException("QR text must not be empty");
        }
        byte[] data = text.getBytes(StandardCharsets.UTF_8);
        int version = chooseVersion(data.length);
        if (version < 0) {
            throw new IllegalArgumentException("QR payload too large: " + data.length + " bytes (max 362)");
        }

        byte[] dataCodewords = buildDataCodewords(data, version);
        byte[] interleaved = interleaveWithEcc(dataCodewords, version);
        int size = version * 4 + 17;

        boolean[] base = new boolean[size * size];
        boolean[] isFunction = new boolean[size * size];
        drawFunctionPatterns(base, isFunction, version, size);
        drawCodewords(base, isFunction, interleaved, size);

        int bestMask = 0;
        long bestPenalty = Long.MAX_VALUE;
        boolean[] bestModules = null;
        for (int mask = 0; mask < 8; mask++) {
            boolean[] candidate = base.clone();
            applyMask(candidate, isFunction, mask, size);
            drawFormatBits(candidate, mask, size);
            long penalty = computePenalty(candidate, size);
            if (penalty < bestPenalty) {
                bestPenalty = penalty;
                bestMask = mask;
                bestModules = candidate;
            }
        }
        return new QrMatrix(version, size, bestMask, bestModules);
    }

    /** Returns the maximum UTF-8 byte length supported at ECC Level M. */
    public static int maxByteLength() {
        return byteCapacity(MAX_VERSION);
    }

    private static int byteCapacity(int version) {
        int totalBits = TOTAL_DATA_CODEWORDS_M[version] * 8;
        int headerBits = 4 + (version <= 9 ? 8 : 16);
        return (totalBits - headerBits) / 8;
    }

    private static int chooseVersion(int byteLen) {
        for (int v = 1; v <= MAX_VERSION; v++) {
            if (byteLen <= byteCapacity(v)) return v;
        }
        return -1;
    }

    private static byte[] buildDataCodewords(byte[] data, int version) {
        int totalData = TOTAL_DATA_CODEWORDS_M[version];
        int totalBits = totalData * 8;
        BitBuffer bb = new BitBuffer(totalBits);

        // Mode indicator: Byte mode = 0100
        bb.appendBits(0b0100, 4);
        // Character count indicator: 8 bits (v1–9) or 16 bits (v10–14)
        bb.appendBits(data.length, version <= 9 ? 8 : 16);
        // Payload bytes
        for (byte b : data) {
            bb.appendBits(b & 0xFF, 8);
        }
        // Terminator (up to 4 zero bits)
        int terminator = Math.min(4, totalBits - bb.length);
        bb.appendBits(0, terminator);
        // Pad to byte boundary
        int mod8 = bb.length % 8;
        if (mod8 != 0) {
            bb.appendBits(0, 8 - mod8);
        }
        // Alternate pad codewords 0xEC and 0x11
        int pad = 0xEC;
        while (bb.length < totalBits) {
            bb.appendBits(pad, 8);
            pad = (pad == 0xEC) ? 0x11 : 0xEC;
        }
        return bb.toBytes();
    }

    private static byte[] interleaveWithEcc(byte[] data, int version) {
        int numBlocks = NUM_BLOCKS_M[version];
        int eccLen = ECC_PER_BLOCK_M[version];
        int totalData = data.length;
        int numShortBlocks = numBlocks - (totalData % numBlocks);
        int shortDataLen = totalData / numBlocks;

        byte[][] dataBlocks = new byte[numBlocks][];
        byte[][] eccBlocks = new byte[numBlocks][];
        byte[] divisor = rsComputeDivisor(eccLen);

        int offset = 0;
        for (int i = 0; i < numBlocks; i++) {
            int blockLen = shortDataLen + (i < numShortBlocks ? 0 : 1);
            byte[] block = new byte[blockLen];
            System.arraycopy(data, offset, block, 0, blockLen);
            offset += blockLen;
            dataBlocks[i] = block;
            eccBlocks[i] = rsComputeRemainder(block, divisor);
        }

        byte[] result = new byte[totalData + numBlocks * eccLen];
        int out = 0;
        int maxDataLen = shortDataLen + (numShortBlocks < numBlocks ? 1 : 0);
        for (int col = 0; col < maxDataLen; col++) {
            for (int b = 0; b < numBlocks; b++) {
                if (col < dataBlocks[b].length) {
                    result[out++] = dataBlocks[b][col];
                }
            }
        }
        for (int col = 0; col < eccLen; col++) {
            for (int b = 0; b < numBlocks; b++) {
                result[out++] = eccBlocks[b][col];
            }
        }
        return result;
    }

    private static byte[] rsComputeDivisor(int degree) {
        byte[] result = new byte[degree];
        result[degree - 1] = 1;
        int root = 1;
        for (int i = 0; i < degree; i++) {
            for (int j = 0; j < degree; j++) {
                result[j] = (byte) rsMultiply(result[j] & 0xFF, root);
                if (j + 1 < degree) {
                    result[j] ^= result[j + 1];
                }
            }
            root = rsMultiply(root, 0x02);
        }
        return result;
    }

    private static byte[] rsComputeRemainder(byte[] data, byte[] divisor) {
        byte[] result = new byte[divisor.length];
        for (byte b : data) {
            int factor = (b ^ result[0]) & 0xFF;
            System.arraycopy(result, 1, result, 0, result.length - 1);
            result[result.length - 1] = 0;
            for (int i = 0; i < result.length; i++) {
                result[i] ^= (byte) rsMultiply(divisor[i] & 0xFF, factor);
            }
        }
        return result;
    }

    private static int rsMultiply(int x, int y) {
        int z = 0;
        for (int i = 7; i >= 0; i--) {
            z = (z << 1) ^ ((z >>> 7) * 0x11D);
            z ^= ((y >>> i) & 1) * x;
        }
        return z;
    }

    private static void drawFunctionPatterns(boolean[] modules, boolean[] isFunction, int version, int size) {
        // Timing patterns
        for (int i = 0; i < size; i++) {
            setFunction(modules, isFunction, size, 6, i, i % 2 == 0);
            setFunction(modules, isFunction, size, i, 6, i % 2 == 0);
        }

        // Finder patterns + separators
        drawFinderPattern(modules, isFunction, size, 3, 3);
        drawFinderPattern(modules, isFunction, size, size - 4, 3);
        drawFinderPattern(modules, isFunction, size, 3, size - 4);

        // Alignment patterns
        int[] alignPos = getAlignmentPatternPositions(version, size);
        int numAlign = alignPos.length;
        for (int i = 0; i < numAlign; i++) {
            for (int j = 0; j < numAlign; j++) {
                // Skip the three corners occupied by finder patterns
                if ((i == 0 && j == 0) || (i == 0 && j == numAlign - 1) || (i == numAlign - 1 && j == 0)) {
                    continue;
                }
                drawAlignmentPattern(modules, isFunction, size, alignPos[i], alignPos[j]);
            }
        }

        // Format information areas (reserved; filled after masking)
        for (int i = 0; i <= 5; i++) {
            setFunction(modules, isFunction, size, 8, i, false);
            setFunction(modules, isFunction, size, i, 8, false);
        }
        setFunction(modules, isFunction, size, 8, 7, false);
        setFunction(modules, isFunction, size, 8, 8, false);
        setFunction(modules, isFunction, size, 7, 8, false);
        for (int i = 0; i < 8; i++) {
            setFunction(modules, isFunction, size, size - 1 - i, 8, false);
        }
        for (int i = 0; i < 7; i++) {
            setFunction(modules, isFunction, size, 8, size - 1 - i, false);
        }
        // Dark module
        setFunction(modules, isFunction, size, 8, size - 8, true);

        // Version information (versions 7+)
        if (version >= 7) {
            drawVersionBits(modules, isFunction, version, size);
        }
    }

    private static void drawFinderPattern(boolean[] modules, boolean[] isFunction, int size, int cx, int cy) {
        for (int dy = -4; dy <= 4; dy++) {
            for (int dx = -4; dx <= 4; dx++) {
                int x = cx + dx;
                int y = cy + dy;
                if (x < 0 || y < 0 || x >= size || y >= size) continue;
                int dist = Math.max(Math.abs(dx), Math.abs(dy));
                boolean dark = dist != 2 && dist != 4;
                setFunction(modules, isFunction, size, x, y, dark);
            }
        }
    }

    private static void drawAlignmentPattern(boolean[] modules, boolean[] isFunction, int size, int cx, int cy) {
        for (int dy = -2; dy <= 2; dy++) {
            for (int dx = -2; dx <= 2; dx++) {
                int dist = Math.max(Math.abs(dx), Math.abs(dy));
                setFunction(modules, isFunction, size, cx + dx, cy + dy, dist != 1);
            }
        }
    }

    private static int[] getAlignmentPatternPositions(int version, int size) {
        if (version == 1) return new int[0];
        int numAlign = version / 7 + 2;
        int step = (version == 32) ? 26 : ((version * 4 + numAlign * 2 + 1) / (numAlign * 2 - 2)) * 2;
        int[] result = new int[numAlign];
        result[0] = 6;
        for (int i = numAlign - 1, pos = size - 7; i >= 1; i--, pos -= step) {
            result[i] = pos;
        }
        return result;
    }

    private static void drawVersionBits(boolean[] modules, boolean[] isFunction, int version, int size) {
        int rem = version;
        for (int i = 0; i < 12; i++) {
            rem = (rem << 1) ^ ((rem >>> 11) * 0x1F25);
        }
        int bits = (version << 12) | rem;
        for (int i = 0; i < 18; i++) {
            boolean bit = ((bits >>> i) & 1) != 0;
            int a = size - 11 + i % 3;
            int b = i / 3;
            setFunction(modules, isFunction, size, a, b, bit);
            setFunction(modules, isFunction, size, b, a, bit);
        }
    }

    private static void drawFormatBits(boolean[] modules, int mask, int size) {
        int data = (ECC_FORMAT_BITS_M << 3) | mask;
        int rem = data;
        for (int i = 0; i < 10; i++) {
            rem = (rem << 1) ^ ((rem >>> 9) * 0x537);
        }
        int bits = ((data << 10) | rem) ^ 0x5412;

        // First copy (top-left finder)
        for (int i = 0; i <= 5; i++) {
            modules[i * size + 8] = getBit(bits, i);
        }
        modules[7 * size + 8] = getBit(bits, 6);
        modules[8 * size + 8] = getBit(bits, 7);
        modules[8 * size + 7] = getBit(bits, 8);
        for (int i = 9; i < 15; i++) {
            modules[8 * size + (14 - i)] = getBit(bits, i);
        }

        // Second copy (top-right and bottom-left finders)
        for (int i = 0; i < 8; i++) {
            modules[8 * size + (size - 1 - i)] = getBit(bits, i);
        }
        for (int i = 8; i < 15; i++) {
            modules[(size - 15 + i) * size + 8] = getBit(bits, i);
        }
        modules[(size - 8) * size + 8] = true;
    }

    private static void drawCodewords(boolean[] modules, boolean[] isFunction, byte[] data, int size) {
        int bitIdx = 0;
        int totalBits = data.length * 8;
        for (int right = size - 1; right >= 1; right -= 2) {
            if (right == 6) right = 5;
            for (int vert = 0; vert < size; vert++) {
                for (int j = 0; j < 2; j++) {
                    int x = right - j;
                    boolean upward = ((right + 1) & 2) == 0;
                    int y = upward ? (size - 1 - vert) : vert;
                    int idx = y * size + x;
                    if (!isFunction[idx] && bitIdx < totalBits) {
                        modules[idx] = ((data[bitIdx >>> 3] >>> (7 - (bitIdx & 7))) & 1) != 0;
                        bitIdx++;
                    }
                }
            }
        }
    }

    private static void applyMask(boolean[] modules, boolean[] isFunction, int mask, int size) {
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                int idx = y * size + x;
                if (isFunction[idx]) continue;
                boolean invert;
                switch (mask) {
                    case 0: invert = (x + y) % 2 == 0; break;
                    case 1: invert = y % 2 == 0; break;
                    case 2: invert = x % 3 == 0; break;
                    case 3: invert = (x + y) % 3 == 0; break;
                    case 4: invert = (x / 3 + y / 2) % 2 == 0; break;
                    case 5: invert = (x * y) % 2 + (x * y) % 3 == 0; break;
                    case 6: invert = ((x * y) % 2 + (x * y) % 3) % 2 == 0; break;
                    case 7: invert = ((x + y) % 2 + (x * y) % 3) % 2 == 0; break;
                    default: throw new AssertionError("Invalid mask: " + mask);
                }
                if (invert) modules[idx] = !modules[idx];
            }
        }
    }

    private static long computePenalty(boolean[] modules, int size) {
        long penalty = 0;

        // Rule 1 & Rule 3 along rows
        for (int y = 0; y < size; y++) {
            boolean runColor = false;
            int runX = 0;
            int[] runHistory = new int[7];
            for (int x = 0; x < size; x++) {
                boolean dark = modules[y * size + x];
                if (dark == runColor) {
                    runX++;
                    if (runX == 5) penalty += 3;
                    else if (runX > 5) penalty += 1;
                } else {
                    addRunHistory(runX, runHistory);
                    if (!runColor) {
                        penalty += countFinderPenalty(runHistory) * 40L;
                    }
                    runColor = dark;
                    runX = 1;
                }
            }
            penalty += terminateFinderPenalty(runColor, runX, runHistory, size) * 40L;
        }

        // Rule 1 & Rule 3 along columns
        for (int x = 0; x < size; x++) {
            boolean runColor = false;
            int runY = 0;
            int[] runHistory = new int[7];
            for (int y = 0; y < size; y++) {
                boolean dark = modules[y * size + x];
                if (dark == runColor) {
                    runY++;
                    if (runY == 5) penalty += 3;
                    else if (runY > 5) penalty += 1;
                } else {
                    addRunHistory(runY, runHistory);
                    if (!runColor) {
                        penalty += countFinderPenalty(runHistory) * 40L;
                    }
                    runColor = dark;
                    runY = 1;
                }
            }
            penalty += terminateFinderPenalty(runColor, runY, runHistory, size) * 40L;
        }

        // Rule 2: 2x2 blocks of same color
        for (int y = 0; y < size - 1; y++) {
            for (int x = 0; x < size - 1; x++) {
                boolean c = modules[y * size + x];
                if (c == modules[y * size + x + 1]
                    && c == modules[(y + 1) * size + x]
                    && c == modules[(y + 1) * size + x + 1]) {
                    penalty += 3;
                }
            }
        }

        // Rule 4: balance of dark and light modules
        int darkCount = 0;
        for (boolean m : modules) {
            if (m) darkCount++;
        }
        int total = size * size;
        int k = (Math.abs(darkCount * 20 - total * 10) + total - 1) / total - 1;
        penalty += Math.max(0, k) * 10L;
        return penalty;
    }

    private static void addRunHistory(int runLen, int[] history) {
        if (history[0] == 0) {
            history[0] = runLen;
            return;
        }
        System.arraycopy(history, 0, history, 1, history.length - 1);
        history[0] = runLen;
    }

    private static int countFinderPenalty(int[] h) {
        int n = h[1];
        boolean core = n > 0 && h[2] == n && h[3] == n * 3 && h[4] == n && h[5] == n;
        if (!core) return 0;
        return ((h[0] >= n * 4 && h[6] >= n) ? 1 : 0) + ((h[6] >= n * 4 && h[0] >= n) ? 1 : 0);
    }

    private static int terminateFinderPenalty(boolean currentColor, int runLen, int[] history, int size) {
        if (currentColor) {
            addRunHistory(runLen, history);
            runLen = 0;
        }
        runLen += size;
        addRunHistory(runLen, history);
        return countFinderPenalty(history);
    }

    private static void setFunction(boolean[] modules, boolean[] isFunction, int size, int x, int y, boolean dark) {
        int idx = y * size + x;
        modules[idx] = dark;
        isFunction[idx] = true;
    }

    private static boolean getBit(int value, int index) {
        return ((value >>> index) & 1) != 0;
    }

    private static final class BitBuffer {
        private final byte[] bytes;
        int length;

        BitBuffer(int capacityBits) {
            this.bytes = new byte[(capacityBits + 7) / 8];
        }

        void appendBits(int value, int numBits) {
            for (int i = numBits - 1; i >= 0; i--) {
                if (((value >>> i) & 1) != 0) {
                    bytes[length >>> 3] |= (byte) (1 << (7 - (length & 7)));
                }
                length++;
            }
        }

        byte[] toBytes() {
            return bytes;
        }
    }
}
