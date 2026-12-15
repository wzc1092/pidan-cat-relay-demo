package cn.catrelay.pilot;

final class SaveReceipt {

    final String number;
    final boolean draft;
    final boolean newlyPlaced;
    final String title;
    final String detail;

    private boolean refreshing;

    private SaveReceipt(String number, boolean draft, boolean newlyPlaced, String title, String detail) {
        this.number = number;
        this.draft  = draft;
        this.newlyPlaced = newlyPlaced;
        this.title  = title;
        this.detail = detail;
    }

    static SaveReceipt care(String number, boolean duplicate, int points) {
        String title;
        String detail;
        if (duplicate) {
            title  = "记录已存在";
            detail = "这条记录已保存，积分只算一次。";
        } else if (points <= 0) {
            title  = "已记录";
            detail = "十分钟内做了同一件事，这次不再加分。";
        } else {
            title  = "照料已记录";
            detail = "试拍积分 +" + points;
        }
        return new SaveReceipt(number, false, false, title, detail);
    }

    static SaveReceipt home(String number, boolean placed, boolean updated) {
        String title;
        String detail;
        if (placed) {
            title  = "已保存";
            detail = updated ? "猫窝资料已更新" : "猫窝已上传";
        } else {
            title  = "私人草稿已保存";
            detail = "还没摆放，只有你能看到。";
        }
        return new SaveReceipt(number, !placed, placed && !updated, title, detail);
    }

    boolean beginRefresh() {
        if (refreshing) return false;
        refreshing = true;
        return true;
    }

    void finishRefresh() {
        refreshing = false;
    }
}
