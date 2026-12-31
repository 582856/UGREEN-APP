package dev.ugphoto.bridge;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/** Presentation metadata only. No paths, images, credentials, or server writes. */
public final class RotationPolicy {
    public interface Store {
        int get(String key);
        boolean put(String key, int degrees);
    }
    private final Store store;
    public RotationPolicy(Store store) { this.store=store; }
    public static int normalize(int degrees) {
        int value=degrees%360;
        return value<0?value+360:value;
    }
    public static String key(String account, long photo) {
        if(account==null || account.isEmpty() || photo<=0) return null;
        try {
            byte[] bytes=MessageDigest.getInstance("SHA-256")
                .digest((account+"\n"+photo).getBytes(StandardCharsets.UTF_8));
            StringBuilder result=new StringBuilder("r1_");
            String hex="0123456789abcdef";
            for(byte b:bytes){int value=b&255;result.append(hex.charAt(value>>>4)).append(hex.charAt(value&15));}
            return result.toString();
        } catch(Exception error) { throw new IllegalStateException("Rotation identity unavailable",error); }
    }
    public int angle(String key) {
        if(key==null)return 0;
        int value=store.get(key);
        return value>=0 && value<360 && value%90==0?value:0;
    }
    public boolean save(String key, int degrees) {
        return key!=null && degrees%90==0 && store.put(key,normalize(degrees));
    }
    public static int next(int current, int nativeDirection) {
        return normalize(current+(nativeDirection==1?90:-90));
    }
}
