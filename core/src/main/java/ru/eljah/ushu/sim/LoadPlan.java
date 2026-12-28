package ru.eljah.ushu.sim;

/** Metres in the hull frame. The turntable and the mass solver read the same manifest.
 * Dimensions bound the packed contents, excluding handles, knots and loose straps. */
public final class LoadPlan {
    private LoadPlan(){}
    public static final double SEAT_RISE=.09, PELVIS=.545+SEAT_RISE;
    public static final double TUBE=.89, ROW=1.35;
    public static double seatX(int i){return (i%2==0?-TUBE:TUBE);}
    public static double seatY(int i){return (1-i/2)*ROW;}
    public static double bayY(int group){return group==0?1.24:group==1?0:-1.34;}
    public static final class Item {
        public final double kg,x,y,z,w,length,height;
        private Item(double mass,double right,double forward,double up,double width,double depth,double h){
            kg=mass;x=right;y=forward;z=up;w=width;length=depth;height=h;
        }
    }
    private static Item bag(int i,double mass,double w,double l){
        return new Item(mass,seatX(i),seatY(i)-.085,.538,w,l,.18);
    }
    // External frame, sports duffel, field pack, roll-top, climbing and canvas pack.
    private static final Item[] BAGS={bag(0,8,.45,.74),bag(1,5,.43,.64),
        bag(2,7,.45,.69),bag(3,6,.43,.71),bag(4,6,.42,.66),bag(5,7,.44,.70)};
    public static Item bag(int seat){return BAGS[seat];}
    public static final Item TENT_A=new Item(4.6,0,1.61,.50,.87,.29,.29);
    public static final Item TENT_B=new Item(3.8,0,1.295,.49,.79,.27,.27);
    public static final Item POTS=new Item(3.2,-.20,.885,.50,.37,.37,.31);
    public static final Item KETTLE=new Item(1.4,.23,.895,.485,.32,.32,.27);
    public static final Item PLAID=new Item(11,-.244,0,.566,.45,.90,.44);
    public static final Item BLUE=new Item(11.5,.244,0,.563,.45,.85,.43);
    public static final Item GUITAR=new Item(2.8,-.235,-1.075,.485,.43,1.00,.19);
    public static final Item SAW=new Item(6.1,.244,-1.087,.485,.36,.865,.28);
    public static final Item MAT=new Item(.6,0,-1.85,.40,.68,.58,.06);
    public static final Item DOG=new Item(10,0,-1.85,.68,.33,.55,.49);
    private static final Item[] ITEMS={TENT_A,TENT_B,POTS,KETTLE,PLAID,BLUE,GUITAR,SAW,MAT,DOG};
    public static int count(){return BAGS.length+ITEMS.length;}
    public static Item item(int i){return i<BAGS.length?BAGS[i]:ITEMS[i-BAGS.length];}
    public static double mass(){
        double m=0;
        for(int i=0;i<count();i++)m+=item(i).kg;
        return m;
    }
}
