package cn.catrelay.pilot;

import java.util.StringJoiner;
import java.util.regex.Pattern;

/** No platform dependencies: the same validation is exercised by the local JVM test. */
final class RelayTagPolicy {
    // Check text records too. Some writers store a link or a contact as plain text.
    private static final Pattern SCHEME = Pattern.compile("[a-z][a-z0-9+.\\-]*:");
    private static final Pattern HOST = Pattern.compile(
            "(?:[a-z0-9][a-z0-9-]{0,62}\\.)+[a-z]{2,63}|(?:[0-9]{1,3}\\.){3}[0-9]{1,3}");
    private static final Pattern PHONE = Pattern.compile("[0-9 +()\\-]{5,}");

    // Both directions must agree. A stale URL can still be a valid NDEF record.
    static boolean bound(String origin,String number,String address,String resolved,String readSlug){
        return number!=null && number.matches("[0-9]{1,12}") && number.equals(resolved)
                && sameAddress(slug(origin,address),readSlug);
    }
    static boolean sameAddress(String read,String expected) {
        return read!=null && read.equals(expected);
    }
    // Only a single short well-known T record, no ID, UTF-8 language code
    // and zero text bytes. Never classify arbitrary text or a second record as empty.
    static boolean emptyText(byte[] bytes) {
        if(bytes==null || bytes.length<6 || bytes[0]!=(byte)0xd1 || bytes[1]!=1 ||
                bytes[3]!='T' || (bytes[4]&0xc0)!=0)return false;
        int lang=bytes[4]&0x3f;
        if(lang<1 || bytes.length!=5+lang || (bytes[2]&255)!=1+lang)return false;
        for(int i=5;i<bytes.length;i++){
            int c=bytes[i]&255;
            boolean letter=c>='a'&&c<='z'||c>='A'&&c<='Z';
            if(!letter && !(i>5 && i<bytes.length-1 && c=='-' && bytes[i-1]!='-'))return false;
        }
        return true;
    }
    static boolean reusableText(byte[] payload) {
        if (payload == null || payload.length < 2) return false;
        int head = payload[0] & 0xFF;
        if ((head & 0xC0) != 0) return false;
        int langLen = head & 0x3F;
        if (langLen < 1 || langLen > 63 || langLen + 1 >= payload.length) return false;
        String lang = new String(payload, 1, langLen, java.nio.charset.StandardCharsets.US_ASCII);
        if (!lang.matches("[A-Za-z][A-Za-z0-9]*(?:-[A-Za-z0-9]+)*")) return false;
        String text;
        try {
            text = java.nio.charset.StandardCharsets.UTF_8.newDecoder()
                .decode(java.nio.ByteBuffer.wrap(payload,1+langLen,payload.length-1-langLen)).toString();
        } catch (java.nio.charset.CharacterCodingException e) { return false; }
        boolean content=false;
        for (char c : text.toCharArray()){
            if (Character.isISOControl(c) && c!='\t' && c!='\r' && c!='\n') return false;
            if (Character.isLetterOrDigit(c))content=true;
        }
        String t=text.replaceFirst("^[\\s\\p{Z}\\uFEFF]+","").trim().toLowerCase(java.util.Locale.ROOT);
        return content && !looksLikeAddressOrContact(t);
    }

    // Unrelated notes remain read-only, even on a Classic tag.
    static boolean spoolLabel(byte[] payload){
        if(!reusableText(payload))return false;
        int offset=1+(payload[0]&63);
        String name=new String(payload,offset,payload.length-offset,java.nio.charset.StandardCharsets.UTF_8).trim();
        return name.matches("(?i)(?:old spool|used spool|旧料盘|旧线盘|(?:bambu(?: lab)? )?(?:PLA|ABS|PETG|TPU|ASA|PVA|PET|PA6|PA12|PC)(?:[ -](?:basic|matte|silk|support|HF|CF|GF|1\\.75 ?mm|[0-9]+g)){0,4})");
    }

    private static boolean looksLikeAddressOrContact(String t) {
        if (t.startsWith("{") || t.startsWith("[") || t.startsWith("/") || t.startsWith("www.")
                || t.contains("://") || SCHEME.matcher(t).lookingAt()) return true;
        if (t.indexOf('@') >= 0 || PHONE.matcher(t).matches()) return true;
        int end = 0;
        while (end < t.length() && "/?#:".indexOf(t.charAt(end)) < 0) end++;
        // Limit the host part separately. A size like "1.75mm" is a material label.
        return end <= 253 && HOST.matcher(t.substring(0,end)).matches();
    }

    static String techNames(String[] names) {
        StringJoiner out=new StringJoiner(" · ");
        for(String name:names)if(name.startsWith("android.nfc.tech."))out.add(name.substring(name.lastIndexOf('.')+1));
        return out.length()==0?"未提供":out.toString();
    }
    // Canonical serialization of exactly one TNF_EMPTY record: MB, ME, SR; no type or payload.
    static boolean blank(byte[] bytes) {
        return bytes!=null && (bytes.length==0 || java.util.Arrays.equals(bytes,new byte[]{(byte)0xd0,0,0}));
    }
    static boolean sameTag(boolean inspecting,byte[] expectedId,byte[] found) {
        return found!=null && found.length>0 && (inspecting || java.util.Arrays.equals(expectedId,found));
    }
    static boolean readBack(byte[] expected,byte[] actual) {
        return expected!=null && expected.length>0 && java.util.Arrays.equals(expected,actual);
    }
    static String guestNumber(String redirect) {
        if(redirect==null || !redirect.matches("/nest/[1-9][0-9]{0,11}"))return null;
        return redirect.substring(6);
    }
    static String slug(String origin,String url) {
        if (origin==null || !origin.startsWith("https://") || url==null
                || !url.startsWith(origin+"/n/")) return null;
        String part=url.substring(origin.length()+3);
        return part.matches("(?:[a-z0-9]{12}|[a-f0-9]{18})") ? part : null;
    }
    static String check(boolean writable,int capacity,int required,boolean occupied,
                        boolean owned,boolean writing,byte[] before,byte[] current) {
        if(!writable) return "这张贴片是只读的，请换一张可写的贴片。";
        if(capacity < required || required<=0) return "贴片可用空间不够，需要 "+required+" 字节。请换一张容量更大的贴片。";
        if(occupied && !owned) return "贴片中有其他内容，已停止写入。请用一张空白的专用贴片。";
        if(writing && (before==null || !java.util.Arrays.equals(before,current)))
            return "贴片内容有变化，请从检查重新开始。";
        return null;
    }
}
