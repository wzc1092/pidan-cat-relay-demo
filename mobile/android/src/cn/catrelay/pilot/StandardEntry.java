package cn.catrelay.pilot;

final class StandardEntry {

    enum Route { NDEF, FORMAT, BLOCKED }

    static Route route(boolean ndef, boolean formatable, boolean refused) {
        if (refused) return Route.BLOCKED;
        if (ndef) return Route.NDEF;
        if (formatable) return Route.FORMAT;
        return Route.BLOCKED;
    }

    static boolean validId(byte[] id) {
        if (id == null) return false;
        int len = id.length;
        if (len != 4 && len != 7 && len != 8 && len != 10) return false;
        for (byte b : id) {
            if (b != 0) return true;
        }
        return false;
    }

    /** The Bambu erase route is only valid on a single-size (4-byte) UID. */
    static boolean classicId(byte[] id) {
        return id != null && id.length == 4;
    }

    static boolean allowFormat(boolean open, boolean inspected,
                               boolean seenNdef, boolean tried,
                               boolean offered) {
        return open && inspected && !seenNdef && !tried && offered;
    }
}
