package ru.eljah.ushu;

/** One slot's ingress into the simulation. Monotonic per-slot sequence,
 * bounded queue, metre paths copied before the gesture buffer can be reused.
 * No absolute coordinates, client clocks or microphone data on this boundary. */
final class MatchOrders {
    static final int FORWARD=0,BACK=1,PLANT=2,RUDDER=3,PATH=4,RESCUE=5;
    private static final int CAPACITY=32;
    private static final class Order{
        int kind,target,count;
        double[] across,along;
        double seconds;
    }
    private final Order[] buffer=new Order[CAPACITY];
    private int size;
    int sequence;
    boolean add(int kind,int target){
        return offer(sequence+1,kind,target,null,null,0,0);
    }
    boolean offer(int seq,int kind,int target,double[] across,double[] along,int count,double seconds){
        if(seq<=sequence||size==CAPACITY||kind<0||kind>RESCUE||target<0||target>8||
                kind>=PLANT&&target>5||kind==RUDDER&&target<4)return false;
        if(kind==PATH){
            if(!(seconds>0&&seconds<Double.POSITIVE_INFINITY)||count<2||count>StrokeGesture.SIZE||
                    across==null||along==null||count>across.length||count>along.length)return false;
            for(int j=0;j<count;j++)
                if(!(Math.abs(across[j])<1e4&&Math.abs(along[j])<1e4))return false;
        }
        if(buffer[size]==null)buffer[size]=new Order();
        Order o=buffer[size++];
        o.kind=kind;o.target=target;
        if(kind==PATH){
            o.seconds=seconds;o.count=count;
            if(o.across==null){
                o.across=new double[StrokeGesture.SIZE];o.along=new double[StrokeGesture.SIZE];
            }
            System.arraycopy(across,0,o.across,0,count);
            System.arraycopy(along,0,o.along,0,count);
        }
        sequence=seq;
        return true;
    }
    void drain(Race race){
        for(int i=0;i<size;i++){
            Order o=buffer[i];
            switch(o.kind){
                case RESCUE:race.rescue();size=0;return;
                case PATH:race.gesture(o.target,o.across,o.along,o.count,o.seconds);break;
                case PLANT:race.plant(o.target);break;
                case RUDDER:race.rudder(o.target);break;
                default:race.command(o.target,o.kind==BACK);
            }
        }
        size=0;
    }
}
