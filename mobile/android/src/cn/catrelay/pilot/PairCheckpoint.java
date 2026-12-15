package cn.catrelay.pilot;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
/** A local resume hint. Never a credential or evidence of a successful write. */
final class PairCheckpoint {
  final String number; final String step; final long at;
  private final byte[] salt, digest;
  private static final String[] STEPS = {"RESUMED_MAP","ARMED","INITIALIZE","ERASE","ZERO","MAPPED","CLEAR","WRITE","READY","VERIFY","SPOOL_READY","SPOOL_WRITE","SPOOL_VERIFY"};
  private PairCheckpoint(String n, String s, long t, byte[] sl, byte[] dg) {
    number = n; step = s; at = t; salt = sl; digest = dg;
  }
  private static byte[] digestOf(byte[] sl, String num, byte[] id) {
    try {
      MessageDigest md = MessageDigest.getInstance("SHA-256");
      md.update(sl); md.update(num.getBytes(java.nio.charset.StandardCharsets.US_ASCII)); md.update(id);
      return md.digest();
    } catch (NoSuchAlgorithmException e) { throw new AssertionError(e); }
  }
  static PairCheckpoint start(String number, String step, long now, byte[] id) {
    if (number == null || !number.matches("[1-9][0-9]{0,11}")) return null;
    if (step == null || !StandardEntry.validId(id)) return null;
    boolean ok = false; for (String s : STEPS) if (s.equals(step)) { ok = true; break; }
    if (!ok || now <= 0) return null;
    byte[] sl = new byte[16]; new SecureRandom().nextBytes(sl);
    return new PairCheckpoint(number, step, now, sl, digestOf(sl, number, id));
  }
  private static void hex(byte[] b, char[] out, int off) {
    final char[] H = "0123456789abcdef".toCharArray();
    for (int i = 0; i < b.length; i++) {
      out[off+i*2] = H[(b[i] & 255) >>> 4];
      out[off+i*2+1] = H[b[i]&0xf];
    }
  }
  private static byte[] unhex(String s) {
    if (s.isEmpty() || (s.length() & 1) != 0) return null;
    byte[] r = new byte[s.length()>>>1];
    for (int i = 0; i < s.length(); i++) {
      int h = s.charAt(i); int v;
      if (h >= '0' && h <= '9') v = h - '0';
      else if (h >= 'a' && h <= 'f') v = h - 'a' + 10; else return null;
      if ((i & 1) == 0) r[i>>>1] = (byte)(v << 4); else r[i>>>1] |= v;
    }
    return r;
  }
  String encode() {
    StringBuilder sb = new StringBuilder("C1:");
    sb.append(number).append(':').append(step).append(':').append(at).append(':');
    char[] h = new char[salt.length*2 + 1 + digest.length*2]; hex(salt, h, 0);
    h[salt.length*2] = ':';
    hex(digest, h, salt.length*2 + 1); return sb.append(h).toString();
  }
  static PairCheckpoint parse(String input, String expectedNumber, long now) {
    if (input == null || input.length()>155 || expectedNumber == null || now <= 0) return null;
    if (!expectedNumber.matches("[1-9][0-9]{0,11}")) return null;
    String[] p = input.split(":", -1);
    if (p.length != 6) return null;
    if (!p[0].equals("C1") || !p[1].equals(expectedNumber)) return null;
    boolean ok = false; for (String s : STEPS) if (s.equals(p[2])) { ok = true; break; }
    if (!ok || p[3].isEmpty()) return null;
    for (int i = 0; i < p[3].length(); i++) if (p[3].charAt(i) < '0' || p[3].charAt(i) > '9') return null;
    if (p[3].length() > 1 && p[3].charAt(0) == '0') return null;
    long t;
    try { t = Long.parseLong(p[3]); } catch (NumberFormatException e) { return null; }
    if (t <= 0 || t > now || now - t > 86400000L) return null;
    byte[] sl = unhex(p[4]), dg = unhex(p[5]);
    if (sl == null || dg == null || sl.length != 16 || dg.length != 32) return null;
    return new PairCheckpoint(p[1], p[2], t, sl, dg);
  }
  boolean matches(byte[] id) {
    return StandardEntry.validId(id) && MessageDigest.isEqual(digest, digestOf(salt, number, id));
  }
  PairCheckpoint advance(String step) {
    boolean ok = false; for (String s : STEPS) if (s.equals(step)) { ok = true; break; }
    return ok ? new PairCheckpoint(number, step, at, salt, digest) : null;
  }
}
