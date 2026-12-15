package cn.catrelay.pilot;

import java.io.IOException;
import java.util.Arrays;
import java.util.function.Consumer;

/** Pure JVM fault injection. All identities, contents and authentication bytes are synthetic. */
public final class TestSpoolErase {
    private static final byte[] ID = {1, 3, 5, 7};
    private static final byte[][] A = fixture(11), B = fixture(91);
    private static final byte[] ZERO = new byte[16];
    private static final byte[] FIRST = {3, 7, (byte) 0xd1, 1, 3, 'T', 2, 'e', 'n', (byte) 0xfe, 0, 0, 0, 0, 0, 0};
    private static int assertions;

    private static byte[][] fixture(int base) {
        byte[][] values = new byte[16][6];
        for (int i = 0; i < values.length; i++) Arrays.fill(values[i], (byte) (base + i));
        return values;
    }

    private static FakeSpool fresh() { return new FakeSpool(ID, A, B); }
    private static void require(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
        assertions++;
    }
    private interface Attempt { void run() throws IOException; }
    private static void refused(String label, Attempt operation) {
        try { operation.run(); }
        catch (IOException expected) { assertions++; return; }
        throw new AssertionError("accepted " + label);
    }
    private static SpoolErase.Scan scan(FakeSpool p) throws IOException {
        return SpoolErase.inspect(p, A, B, ID);
    }
    private static void checkedEmpty(FakeSpool p) {
        int count = 0;
        for (int i = 1; i < 64; i++) {
            if (i % 4 == 3) continue;
            require(Arrays.equals(p.memory[i], ZERO), "clear receipt before block " + i + " was empty");
            count++;
        }
        require(count == 47, "missing data blocks");
        FakeSpool initial = fresh();
        for (int i = 3; i < 64; i += 4)
            require(Arrays.equals(p.memory[i], initial.memory[i]), "clear changed settings " + i);
        require(Arrays.equals(p.memory[0], initial.memory[0]), "manufacturer changed");
    }
    private static void prepare(FakeSpool p, SpoolErase.Scan initial) throws IOException {
        SpoolErase.prepare(p, A, B, ID, initial, () -> true, () -> checkedEmpty(p));
    }
    private static void assertMapped(FakeSpool p) throws IOException {
        require(scan(p).kind == SpoolErase.Kind.MAPPED, "mapping not detected");
        require(Arrays.equals(p.memory[0], fresh().memory[0]), "manufacturer changed after preparation");
        require(!p.history.contains(0), "wrote manufacturer block");
        for (int block = 1; block < 64; block++) {
            int s = block / 4;
            byte[] expected = new byte[16];
            if (block % 4 == 3) {
                for (int i = 0; i < 6; i++) expected[i] = (byte) (s == 0 ? 0xa0 + i : (i % 2 == 0 ? 0xd3 : 0xf7));
                int[] config = s == 0 ? new int[]{0x78, 0x77, 0x88, 0xc1} : new int[]{0x7f, 0x07, 0x88, 0x40};
                for (int i = 0; i < 4; i++) expected[i + 6] = (byte) config[i];
                System.arraycopy(B[s], 0, expected, 10, 6);
            } else if (block == 1 || block == 2) {
                for (int i = 0; i < 16; i += 2) { expected[i] = 3; expected[i+1] = (byte) 0xe1; }
                if (block == 1) { expected[0] = 0x14; expected[1] = 1; }
            } else if (block == 4) expected = FIRST;
            require(Arrays.equals(p.memory[block], expected), "unexpected NDEF layout at " + block);
        }
    }
    private static FakeSpool complete() throws IOException {
        FakeSpool p = fresh();
        SpoolErase.Scan approved = scan(p);
        require(approved.kind == SpoolErase.Kind.RAW, "factory classification");
        require(scan(p).kind == SpoolErase.Kind.RAW && p.writes == 0, "cancel and re-inspect");
        int[] clears = {0};
        SpoolErase.prepare(p, A, B, ID, approved, () -> true, () -> {
            checkedEmpty(p);
            clears[0]++;
        });
        require(clears[0] == 1, "must see one verified erase");
        assertMapped(p);
        require(p.history.get(p.writes - 1) == 3, "directory must publish last");
        int before = p.writes;
        prepare(p, scan(p));
        require(before == p.writes, "already mapped tag changed");
        return p;
    }
    private static void interruptEveryWrite(FakeSpool baseline) throws IOException {
        for (int cut = 1; cut <= baseline.writes; cut++) {
            FakeSpool p = fresh();
            SpoolErase.Scan approved = scan(p);
            p.loseAfter = cut;
            refused("lost physical write " + cut, () -> prepare(p, approved));
            require(p.writes == cut, "write after removal " + cut);
            refused("reader while tag absent", () -> scan(p));
            p.reconnect();
            SpoolErase.Scan resumed = scan(p);
            require(p.writes == cut, "inspection replayed a write");
            if (resumed.kind != SpoolErase.Kind.MAPPED) prepare(p, resumed);
            assertMapped(p);
            require(p.history.equals(baseline.history), "replayed or skipped work at cut " + cut);
        }
        System.out.println("PASS tag loss after every write (" + baseline.writes
                + " positions), read-only reinspection and fresh consent; same operation trace");
    }
    private static void rejectBeforeFirstWrite(String label, Consumer<FakeSpool> mutate) throws IOException {
        FakeSpool p = fresh();
        SpoolErase.Scan approved = scan(p);
        mutate.accept(p);
        refused(label, () -> prepare(p, approved));
        require(p.writes == 0, "wrote on " + label);
    }
    private static void failures() throws IOException {
        rejectBeforeFirstWrite("changed data after approval", p -> p.memory[62][9] ^= 7);
        rejectBeforeFirstWrite("missing last sector", p -> p.badLayout = 15);
        rejectBeforeFirstWrite("unreadable last trailer", p -> p.unreadable = 63);
        rejectBeforeFirstWrite("short read", p -> p.shortRead = 62);
        rejectBeforeFirstWrite("unrecognized settings", p -> p.memory[63][9] ^= 1);
        rejectBeforeFirstWrite("bad authentication A", p -> p.memory[63][0] ^= 3);
        rejectBeforeFirstWrite("bad authentication B", p -> p.memory[63][11] ^= 3);
        rejectBeforeFirstWrite("changed manufacturer data", p -> p.memory[0][15] ^= 1);
        FakeSpool foreign = fresh();
        Arrays.fill(foreign.memory[1], (byte) 'X');
        refused("foreign card", () -> scan(foreign));
        require(foreign.writes == 0, "foreign tag changed");
        FakeSpool wrong = fresh();
        refused("other identity", () -> SpoolErase.inspect(wrong, A, B, new byte[]{1, 2, 3, 4}));
        refused("missing approval", () -> prepare(wrong, null));
        require(wrong.writes == 0, "identity/consent check must precede mutation");

        FakeSpool paused = fresh();
        SpoolErase.Scan before = scan(paused);
        refused("paused before write", () -> SpoolErase.prepare(paused, A, B, ID, before,
                () -> false, () -> { throw new AssertionError("reported erase"); }));
        require(paused.writes == 0, "background write");
        refused("paused while erasing", () -> SpoolErase.prepare(paused, A, B, ID, before,
                () -> paused.writes < 2, () -> { throw new AssertionError("reported erase"); }));
        require(paused.writes == 3 && Arrays.equals(paused.memory[63], fresh().memory[63]),
                "must restore temporary settings only");
        prepare(paused, scan(paused));
        assertMapped(paused);

        FakeSpool ready = fresh();
        boolean[] active = {true};
        refused("pause at verified erase", () -> SpoolErase.prepare(ready, A, B, ID, scan(ready),
                () -> active[0], () -> { checkedEmpty(ready); active[0] = false; }));
        SpoolErase.Scan blank = scan(ready);
        require(blank.kind == SpoolErase.Kind.CLEARED, "missing cleared checkpoint");
        prepare(ready, blank);
        assertMapped(ready);

        for (boolean silent : new boolean[]{false, true}) {
            FakeSpool fault = fresh();
            if (silent) fault.dropWrite = 62;
            else fault.rejectWrite = 62;
            refused("failed data write", () -> SpoolErase.prepare(fault, A, B, ID, scan(fault),
                    () -> true, () -> { throw new AssertionError("false clear receipt"); }));
            require(Arrays.equals(fault.memory[63], fresh().memory[63]), "settings left changed");
            require(!fault.history.contains(61), "continued after failed write");
        }
        FakeSpool changed = fresh();
        changed.dropWrite = 4;
        refused("dropped erase", () -> prepare(changed, scan(changed)));
        require(!changed.history.contains(1), "published after incomplete erase");
        for (int lost : new int[]{7, 4, 1, 2}) {
            FakeSpool fault = fresh();
            for (int i = 1; i < 64; i++) if (i % 4 != 3) fault.memory[i] = ZERO.clone();
            fault.dropWrite = lost;
            refused("dropped mapping write " + lost, () -> prepare(fault, scan(fault)));
            require(scan(fault).kind != SpoolErase.Kind.MAPPED, "falsely reported mapping " + lost);
            fault.dropWrite = -1;
            prepare(fault, scan(fault));
            assertMapped(fault);
        }
        FakeSpool reused = fresh();
        prepare(reused, scan(reused));
        int writes = reused.writes;
        reused.memory[4][5] = 'U'; // now a different record, not the exact preparation marker
        refused("unrelated content in previously prepared layout", () -> scan(reused));
        require(reused.writes == writes, "existing record changed");
        System.out.println("PASS cancellation, permissions, stale consent, foreign data, short reads and failed writes");
    }
    public static void main(String[] args) throws IOException {
        FakeSpool baseline = complete();
        failures();
        interruptEveryWrite(baseline);
        System.out.println("PASS " + assertions + " simulated assertions; no phone or physical tag");
    }
}
