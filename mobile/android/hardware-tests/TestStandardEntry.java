package cn.catrelay.pilot;

public final class TestStandardEntry {

    public static void main(String[] args) {
        // === 8 route cases ===

        // 1. refused=true  → BLOCKED (overrides everything)
        checkRoute(StandardEntry.route(true, true, true), StandardEntry.Route.BLOCKED);

        // 2. ndef=true, formatable=true, refused=false → NDEF
        checkRoute(StandardEntry.route(true, true, false), StandardEntry.Route.NDEF);

        // 3. ndef=true, formatable=false, refused=false → NDEF
        checkRoute(StandardEntry.route(true, false, false), StandardEntry.Route.NDEF);

        // 4. ndef=false, formatable=true, refused=false → FORMAT
        checkRoute(StandardEntry.route(false, true, false), StandardEntry.Route.FORMAT);

        // 5. ndef=false, formatable=false, refused=false → BLOCKED
        checkRoute(StandardEntry.route(false, false, false), StandardEntry.Route.BLOCKED);

        // 6. refused=true, ndef=false, formatable=true → BLOCKED
        checkRoute(StandardEntry.route(false, true, true), StandardEntry.Route.BLOCKED);

        // 7. refused=true, ndef=false, formatable=false → BLOCKED
        checkRoute(StandardEntry.route(false, false, true), StandardEntry.Route.BLOCKED);

        // 8. refusal with NDEF and no format interface
        checkRoute(StandardEntry.route(true, false, true), StandardEntry.Route.BLOCKED);

        // === 32 allowFormat cases ===
        // allowFormat(open, inspected, seenNdef, tried, offered)
        // Only allowed when: open=true, inspected=true, seenNdef=false, tried=false, offered=true


        for (int i = 0; i < 32; i++) {
            boolean open      = (i & 16) != 0;
            boolean inspected = (i & 8)  != 0;
            boolean seenNdef  = (i & 4)  != 0;
            boolean tried     = (i & 2)  != 0;
            boolean offered   = (i & 1)  != 0;

            boolean expected = open && inspected && !seenNdef && !tried && offered;
            boolean actual   = StandardEntry.allowFormat(open, inspected, seenNdef, tried, offered);

            if (actual != expected) {
                throw new AssertionError(
                        "allowFormat(" + open + "," + inspected + ","
                        + seenNdef + "," + tried + "," + offered
                        + ") = " + actual + " expected " + expected);
            }
        }

        // === validId tests ===

        // null → false
        if (StandardEntry.validId(null)) throw new AssertionError("validId(null) should be false");

        // length 4, non-empty
        if (!StandardEntry.validId(new byte[]{1, 2, 3, 4}))
            throw new AssertionError("validId len=4 non-empty should be true");

        // length 4, all zeros → false
        if (StandardEntry.validId(new byte[]{0, 0, 0, 0}))
            throw new AssertionError("validId len=4 all-zero should be false");

        // length 7, non-empty
        if (!StandardEntry.validId(new byte[]{0, 0, 0, 0, 0, 0, 1}))
            throw new AssertionError("validId len=7 non-empty should be true");

        // length 7, all zeros → false
        if (StandardEntry.validId(new byte[]{0, 0, 0, 0, 0, 0, 0}))
            throw new AssertionError("validId len=7 all-zero should be false");

        // length 8, non-empty
        if (!StandardEntry.validId(new byte[]{1, 0, 0, 0, 0, 0, 0, 0}))
            throw new AssertionError("validId len=8 non-empty should be true");

        // length 8, all zeros → false
        if (StandardEntry.validId(new byte[]{0, 0, 0, 0, 0, 0, 0, 0}))
            throw new AssertionError("validId len=8 all-zero should be false");

        // length 10, non-empty
        if (!StandardEntry.validId(new byte[]{0, 0, 0, 0, 0, 0, 0, 0, 0, 1}))
            throw new AssertionError("validId len=10 non-empty should be true");

        // length 10, all zeros → false
        if (StandardEntry.validId(new byte[]{0, 0, 0, 0, 0, 0, 0, 0, 0, 0}))
            throw new AssertionError("validId len=10 all-zero should be false");

        // length 0 → false
        if (StandardEntry.validId(new byte[]{}))
            throw new AssertionError("validId len=0 should be false");

        // length 1 → false
        if (StandardEntry.validId(new byte[]{1}))
            throw new AssertionError("validId len=1 should be false");

        // length 3 → false
        if (StandardEntry.validId(new byte[]{1, 2, 3}))
            throw new AssertionError("validId len=3 should be false");

        // length 5 → false
        if (StandardEntry.validId(new byte[]{1, 2, 3, 4, 5}))
            throw new AssertionError("validId len=5 should be false");

        // length 6 → false
        if (StandardEntry.validId(new byte[]{1, 2, 3, 4, 5, 6}))
            throw new AssertionError("validId len=6 should be false");

        // length 9 → false
        if (StandardEntry.validId(new byte[]{1, 2, 3, 4, 5, 6, 7, 8, 9}))
            throw new AssertionError("validId len=9 should be false");

        // length 11 → false
        if (StandardEntry.validId(new byte[]{1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11}))
            throw new AssertionError("validId len=11 should be false");
    }

    private static void checkRoute(StandardEntry.Route actual, StandardEntry.Route expected) {
        if (actual != expected) {
            throw new AssertionError("route returned " + actual + " expected " + expected);
        }
    }
}
