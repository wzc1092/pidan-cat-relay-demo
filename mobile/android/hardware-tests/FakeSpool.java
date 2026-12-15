package cn.catrelay.pilot;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * In-memory test fixture. The caller supplies two sets of synthetic test bytes.
 * No Android, physical reader, production key routine or production access checks.
 */
public final class FakeSpool implements SpoolErase.Port {
    public final byte[][] memory = new byte[64][16];
    public final List<Integer> history = new ArrayList<>();
    public int writes;
    public int loseAfter = -1;
    public int unreadable = -1, shortRead = -1, rejectWrite = -1, dropWrite = -1;
    public int badLayout = -1;
    private boolean connected = true, asB;
    private int sector = -1;

    public FakeSpool(byte[] uid, byte[][] a, byte[][] b) {
        if (uid.length != 4 || a.length != 16 || b.length != 16) throw new IllegalArgumentException();
        System.arraycopy(uid, 0, memory[0], 0, 4);
        memory[0][4] = (byte) (uid[0] ^ uid[1] ^ uid[2] ^ uid[3]);
        memory[0][5] = 8;
        memory[0][6] = 4;
        for (int s = 0; s < 16; s++) {
            if (a[s].length != 6 || b[s].length != 6) throw new IllegalArgumentException();
            byte[] t = memory[s * 4 + 3];
            System.arraycopy(a[s], 0, t, 0, 6);
            System.arraycopy(b[s], 0, t, 10, 6);
            t[6] = t[7] = t[8] = (byte) 0x87;
            t[9] = 0x69;
        }
        for (int i = 1; i < 64; i++) {
            if (i % 4 != 3) Arrays.fill(memory[i], (byte) (i + 1));
        }
        field(1, "A00-K0");
        System.arraycopy("GFA00".getBytes(StandardCharsets.US_ASCII), 0, memory[1], 8, 5);
        field(2, "PLA");
        field(4, "PLA Basic");
        java.nio.ByteBuffer.wrap(memory[5]).order(java.nio.ByteOrder.LITTLE_ENDIAN)
                .putShort(4, (short) 1000).putFloat(8, 1.75f);
    }

    private void field(int block, String value) {
        memory[block] = Arrays.copyOf(value.getBytes(StandardCharsets.US_ASCII), 16);
    }

    public void reconnect() {
        connected = true;
        sector = -1;
        loseAfter = -1;
    }

    @Override public int sectorToBlock(int s) { return 4 * s; }
    @Override public int getBlockCountInSector(int s) { return s == badLayout ? 3 : 4; }

    private void online() throws IOException {
        if (!connected) throw new IOException("test tag absent");
    }

    private boolean select(int s, byte[] supplied, boolean useB) throws IOException {
        online();
        sector = -1;
        if (s < 0 || s >= 16) throw new IOException("invalid test sector");
        int start = useB ? 10 : 0;
        byte[] expected = Arrays.copyOfRange(memory[4 * s + 3], start, start + 6);
        if (!Arrays.equals(supplied, expected)) return false;
        sector = s;
        asB = useB;
        return true;
    }

    @Override public boolean authenticateSectorWithKeyA(int s, byte[] key) throws IOException {
        return select(s, key, false);
    }
    @Override public boolean authenticateSectorWithKeyB(int s, byte[] key) throws IOException {
        return select(s, key, true);
    }

    private void checked(int block) throws IOException {
        online();
        if (block < 0 || block >= memory.length || block / 4 != sector)
            throw new IOException("test block outside authenticated sector");
    }

    // Decode each redundant bit independently of the app's mapping code.
    private static int access(byte[] t, int group) throws IOException {
        int mask = 1 << group;
        int c1 = t[7] >>> 4 & mask, c2 = t[8] & mask, c3 = t[8] >>> 4 & mask;
        if (c1 == (t[6] & mask) || c2 == (t[6] >>> 4 & mask) || c3 == (t[7] & mask))
            throw new IOException("invalid test access bits");
        return (c1 * 4 + c2 * 2 + c3) >>> group;
    }

    @Override public byte[] readBlock(int block) throws IOException {
        checked(block);
        if (unreadable == block) throw new IOException("injected read error");
        byte[] result = memory[block].clone();
        if (block % 4 == 3) {
            Arrays.fill(result, 0, 6, (byte) 0);
            Arrays.fill(result, 10, 16, (byte) 0);
        } else {
            int code = access(memory[sector * 4 + 3], block % 4);
            if (code == 7 || (!asB && (code == 3 || code == 5)))
                throw new IOException("test data read refused");
        }
        return block == shortRead ? Arrays.copyOf(result, 15) : result;
    }

    @Override public void writeBlock(int block, byte[] value) throws IOException {
        checked(block);
        if (block == 0) throw new AssertionError("attempted manufacturer write");
        if (value == null || value.length != 16) throw new AssertionError("invalid write length");
        if (block == rejectWrite) throw new IOException("injected write error");
        byte[] trailer = memory[sector * 4 + 3];
        int mode = access(trailer, block % 4);
        if (block % 4 == 3) {
            if (!asB || (mode != 3 && mode != 5)) throw new IOException("test settings locked");
            for (int group = 0; group < 4; group++) access(value, group);
            if (mode == 5) {
                // This mode permits changing settings only. A write cannot replace either key.
                for (int i = 0; i < 16; i++) {
                    if ((i < 6 || i >= 10) && trailer[i] != value[i])
                        throw new AssertionError("key slot changed in settings-only mode");
                }
            }
        } else if (mode != 0 && !(asB && (mode == 3 || mode == 4 || mode == 6))) {
            throw new IOException("test data write refused");
        }
        if (block != dropWrite) memory[block] = value.clone();
        history.add(block);
        if (++writes == loseAfter) {
            connected = false;
            sector = -1;
            throw new IOException("injected loss after physical write " + writes);
        }
    }
}
