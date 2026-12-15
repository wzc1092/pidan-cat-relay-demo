package cn.catrelay.pilot;

/** The API stores the source CRS. Only display positions in the map's native CRS. */
final class MapPolicy {
    enum Mode { SKIP, DRAW, TRANSLATE }
    static Mode mode(String crs,double lat,double lng) {
        if(!(Math.abs(lat)<=90 && Math.abs(lng)<=180))return Mode.SKIP;
        if("GCJ02".equals(crs))return Mode.DRAW;
        return "WGS84".equals(crs)?Mode.TRANSLATE:Mode.SKIP;
    }
    static boolean ownPin(boolean mine,boolean placed,boolean archived,boolean sample,String number){
        return mine && placed && !archived && !sample && number!=null && number.matches("[0-9]{1,12}");
    }
    static boolean visiblePin(boolean mine,boolean placed,boolean archived,boolean sample,String number,String selected){
        return ownPin(mine,placed,archived,sample,number) && (selected==null || selected.equals(number));
    }
    // Forward display estimate only. The saved GPS fix is never replaced without a map tap.
    // Adapted from wandergis/coordtransform, index.js 5c153db04cdb1dbe03be55aa5de87c600b4b5b4e.
    // MIT, Copyright (c) 2015 记忆的残骸. See assets/coordtransform-LICENSE.txt.
    static double[] preview(String crs,double lat,double lng){
        Mode mode=mode(crs,lat,lng);
        if(mode==Mode.SKIP)return null;
        if(mode==Mode.DRAW)return new double[]{lat,lng};
        if(!(lng>73.66 && lng<135.05 && lat>3.86 && lat<53.55))return null;
        double x=lng-105, y=lat-35, root=Math.sqrt(Math.abs(x));
        double u=x*Math.PI,v=y*Math.PI;
        double common=20*(Math.sin(6*u)+Math.sin(2*u));
        double dy=-100+2*x+3*y+.2*y*y+.1*x*y+.2*root+
            (common+20*Math.sin(v)+40*Math.sin(v/3)+160*Math.sin(v/12)+320*Math.sin(v/30))*2/3;
        double dx=300+x+2*y+.1*x*x+.1*x*y+.1*root+
            (common+20*Math.sin(u)+40*Math.sin(u/3)+150*Math.sin(u/12)+300*Math.sin(u/30))*2/3;
        double r=Math.toRadians(lat),a=6378245.0,e=0.00669342162296594323;
        double m=1-e*Math.sin(r)*Math.sin(r);
        return new double[]{lat+Math.toDegrees(dy*m*Math.sqrt(m)/(a*(1-e))),
                            lng+Math.toDegrees(dx*Math.sqrt(m)/(a*Math.cos(r)))};
    }
}
