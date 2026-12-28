package ru.eljah.ushu;

import ru.eljah.ushu.sim.GeoRiver;
import static java.lang.Math.*;

/** Absolute survey chainage and the zero-based column of the selected cell.
 * The atlas address bar uses one-based columns, the game uses 0..16. */
final class AtlasLaunch {
    final double at;
    final int band;
    private AtlasLaunch(double at,int band){this.at=at;this.band=band;}
    static AtlasLaunch parse(String metres,String column){
        if(metres==null)return null;
        double at;
        try{at=Double.parseDouble(metres);}catch(NumberFormatException e){return null;}
        if(!(at>=0&&at<=GeoRiver.FINISH+.01))return null;
        int j=8;
        if(column!=null)try{j=Integer.parseInt(column);}catch(NumberFormatException ignored){}
        return new AtlasLaunch(min(at,GeoRiver.FINISH),j>=0&&j<17?j:8);
    }
    int origin(){return at<GeoRiver.START?0:GeoRiver.START;}

    // Try the indicated channel first. Only change the cross-section if the
    // entire row is too shallow, too narrow or occupied by obstacles.
    boolean place(Race race){
        GeoRiver f=(GeoRiver)race.river;
        double s=race.station, target=f.stripCenter(band,s);
        double left=f.left(s)+1.1,right=f.right(s)-1.1;
        if(left>right)return false;
        target=max(left,min(right,target));
        double step=min(.25,max(.035,(right-left)*.12));
        int count=(int)ceil(max(target-left,right-target)/step);
        for(int n=0;n<=count+1;n++){
            // Even a very narrow channel may fit the boat exactly at centre.
            for(int sign=-1;sign<=1;sign+=2){
                double d=n>count?(left+right)*.5:target+sign*step*n;
                if(d<left||d>right||sign==1&&(n==0||n>count))continue;
                if(!race.boat.tryPlace(s,d-f.center(s))||!race.landmarks.clear(race.boat))continue;
                if(race.islandWood!=null&&race.islandWood.resolve(race.boat,0))continue;
                boolean clear=true;
                for(TreeGap g:race.gaps)if(g.first-5<=s&&g.last+5>=s&&g.touches(race.boat)){clear=false;break;}
                if(clear)return true;
            }
        }
        return false;
    }
}
