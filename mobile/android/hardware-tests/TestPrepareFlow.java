package cn.catrelay.pilot;

public final class TestPrepareFlow {

    public static void main(String[] args) {
        testNormalPath();
        testNoCatHomeId_stopsAtBegin();
        testPatchIncompatible_stopsAtBegin();
        testExistingHome_stopsAtBegin();
        testNetworkRetry_staysAtLookup();
        testNetworkOkNoMatch_stops();
        testStoppedCannotRestart();
        testOutOfOrder_stops();
        testNoSecondWrite();
        testManualStop();
        testBeginMultiplePaths_stops();
        testBeginZeroPaths_stops();
        System.out.println("All tests passed.");
    }

    /* ---- normal path ---- */
    private static void testNormalPath() {
        PrepareFlow f = PrepareFlow.create();
        eq(PrepareFlow.Stage.INSPECT, f.stage());

        f.begin(true, false, false, true);
        eq(PrepareFlow.Stage.CONFIRM, f.stage());

        f.approve(true, true, true);
        eq(PrepareFlow.Stage.PREPARE, f.stage());

        f.prepared(true);
        eq(PrepareFlow.Stage.VERIFY_EMPTY, f.stage());

        f.empty(true);
        eq(PrepareFlow.Stage.READY, f.stage());

        f.write(true, true);
        eq(PrepareFlow.Stage.WRITE, f.stage());

        f.wrote(true);
        eq(PrepareFlow.Stage.VERIFY_URL, f.stage());

        f.verify(true);
        eq(PrepareFlow.Stage.LOOKUP, f.stage());

        f.resolved(true, true);
        eq(PrepareFlow.Stage.BOUND, f.stage());
        eq(true, f.isBound());
    }

    /* ---- 反例1: no cat-home id (hasRoom=false) ---- */
    private static void testNoCatHomeId_stopsAtBegin() {
        PrepareFlow f = PrepareFlow.create();
        f.begin(true, false, false, false);
        eq(PrepareFlow.Stage.STOPPED, f.stage());
        eq(false, f.isBound());
    }

    /* ---- 反例2: patch incompatible (canFormat=false, writableRecord=false) ---- */
    private static void testPatchIncompatible_stopsAtBegin() {
        PrepareFlow f = PrepareFlow.create();
        f.begin(false, false, false, true);
        eq(PrepareFlow.Stage.STOPPED, f.stage());
    }

    /* ---- 反例3: already has other cat-home URL (existingHome=true) ---- */
    private static void testExistingHome_stopsAtBegin() {
        PrepareFlow f = PrepareFlow.create();
        f.begin(true, false, true, true);
        eq(PrepareFlow.Stage.STOPPED, f.stage());
    }

    /* ---- network retry: stays at LOOKUP ---- */
    private static void testNetworkRetry_staysAtLookup() {
        PrepareFlow f = PrepareFlow.create();
        f.begin(true, false, false, true);
        f.approve(true, true, true);
        f.prepared(true);
        f.empty(true);
        f.write(true, true);
        f.wrote(true);
        f.verify(true);
        eq(PrepareFlow.Stage.LOOKUP, f.stage());

        // first attempt: network down -> retry (stay at LOOKUP)
        f.resolved(false, false);
        eq(PrepareFlow.Stage.LOOKUP, f.stage());

        // second attempt: network ok and matched -> BOUND
        f.resolved(true, true);
        eq(PrepareFlow.Stage.BOUND, f.stage());
    }

    /* ---- network ok but no match -> STOPPED ---- */
    private static void testNetworkOkNoMatch_stops() {
        PrepareFlow f = PrepareFlow.create();
        f.begin(false, true, false, true);
        f.approve(true, true, true);
        f.prepared(true);
        f.empty(true);
        f.write(true, true);
        f.wrote(true);
        f.verify(true);
        eq(PrepareFlow.Stage.LOOKUP, f.stage());

        f.resolved(true, false);
        eq(PrepareFlow.Stage.STOPPED, f.stage());
    }

    /* ---- STOPPED cannot restart ---- */
    private static void testStoppedCannotRestart() {
        PrepareFlow f = PrepareFlow.create();
        f.stop();
        eq(PrepareFlow.Stage.STOPPED, f.stage());

        // all methods on STOPPED should remain STOPPED
        f.begin(true, false, false, true);
        eq(PrepareFlow.Stage.STOPPED, f.stage());

        f.approve(true, true, true);
        eq(PrepareFlow.Stage.STOPPED, f.stage());
    }

    /* ---- out-of-order calls cause STOPPED ---- */
    private static void testOutOfOrder_stops() {
        PrepareFlow f = PrepareFlow.create();
        // call approve while still at INSPECT
        f.approve(true, true, true);
        eq(PrepareFlow.Stage.STOPPED, f.stage());
    }

    /* ---- no second write: after STOPPED, write() does nothing ---- */
    private static void testNoSecondWrite() {
        PrepareFlow f = PrepareFlow.create();
        f.begin(true, false, false, true);
        f.approve(true, true, true);
        f.prepared(true);
        f.empty(true);
        f.write(true, true);
        f.wrote(false); // write failed
        eq(PrepareFlow.Stage.STOPPED, f.stage());

        // try write again
        f.write(true, true);
        eq(PrepareFlow.Stage.STOPPED, f.stage());
    }

    /* ---- manual stop ---- */
    private static void testManualStop() {
        PrepareFlow f = PrepareFlow.create();
        f.begin(true, false, false, true);
        eq(PrepareFlow.Stage.CONFIRM, f.stage());

        f.stop();
        eq(PrepareFlow.Stage.STOPPED, f.stage());
        eq(false, f.isBound());
    }

    /* ---- multiple usable paths -> STOPPED ---- */
    private static void testBeginMultiplePaths_stops() {
        PrepareFlow f = PrepareFlow.create();
        f.begin(true, true, false, true);
        eq(PrepareFlow.Stage.STOPPED, f.stage());
    }

    /* ---- zero usable paths -> STOPPED ---- */
    private static void testBeginZeroPaths_stops() {
        PrepareFlow f = PrepareFlow.create();
        f.begin(false, false, false, true);
        eq(PrepareFlow.Stage.STOPPED, f.stage());
    }

    /* ---- helpers ---- */
    private static void eq(Object expected, Object actual) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError("expected: " + expected + " but was: " + actual);
        }
    }
}
