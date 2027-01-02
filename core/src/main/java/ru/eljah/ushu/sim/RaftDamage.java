package ru.eljah.ushu.sim;

import static java.lang.Math.*;

/** Per-float deformation. Local axes point to starboard and bow.
 * SI units, with a game calibration of 12 kJ per completely displaced float. */
public final class RaftDamage {
    static final double LIMIT=12000;
    private static final double STRETCH=.06, ANGLE=PI/45;
    static final double TIP=Boat.LENGTH*.5-Boat.PONTOON_RADIUS;
    private final Boat owner;
    private final double[] loss={0,0},sn={0,0},cs={1,1};
    private final double[] centre={-Boat.PONTOON_OFFSET,Boat.PONTOON_OFFSET};
    private boolean dirty;
    boolean enabled;
    private int tick,count;
    private double speed;
    // Transient per-substep impulse and peak over the current tick. All
    // fall decisions are complete before a network snapshot is taken.
    private double jx,jy,jz,acceleration;
    private static final class Contact {
        Object key;
        int first,last;
        double port,starboard;
    }
    private Contact[] recent;

    RaftDamage(Boat owner){this.owner=owner;}
    public void enable(){enabled=true;}
    public double level(int side){return loss[side]/LIMIT;}
    public double sin(int side){return sn[side];}
    public double cos(int side){return cs[side];}
    public double offset(int side,double s){return centre[side]+s*sn[side];}
    public double along(int side,double s){return s*cs[side];}
    public double beam(){return offset(1,TIP)-offset(0,TIP)+2*Boat.PONTOON_RADIUS;}
    public int repairSeconds(){
        double total=loss[0]+loss[1];
        return total==0?0:50+(int)ceil(90*total/LIMIT);
    }
    public void repair(){
        loss[0]=loss[1]=0;
        dirty=true;
        apply();
    }
    /** Use the damaged shape for a separate launch probe. */
    public void copyFrom(RaftDamage other){
        enabled=other.enabled;
        loss[0]=other.loss[0];
        loss[1]=other.loss[1];
        dirty=true;
        apply();
    }
    void add(double joules,double rightFraction){
        if(!enabled||!(joules>0))return;
        double a=min(LIMIT,loss[0]+joules*(1-rightFraction)),b=min(LIMIT,loss[1]+joules*rightFraction);
        dirty|=a!=loss[0]||b!=loss[1];
        loss[0]=a;loss[1]=b;
    }
    // Do not move a contact during an impulse solve or while traversing slices.
    void apply(){
        if(!dirty)return;
        for(int i=0;i<2;i++){
            double d=(2*i-1)*level(i);
            centre[i]=(2*i-1)*Boat.PONTOON_OFFSET+STRETCH*d;
            sn[i]=Math.sin(ANGLE*d);
            cs[i]=Math.cos(ANGLE*d);
        }
        dirty=false;
        owner.rebuildShells();
    }

    /** Maximum approach speed on a first-contact tick, in m/s. A new
     * encounter with the same object needs one clear second. */
    public double impactSpeed(){return speed;}
    /** Largest change in linear velocity per second from a new impact, m/s². */
    public double impactAcceleration(){return acceleration;}
    public void beginTick(){
        tick++;
        speed=acceleration=jx=jy=jz=0;
        for(int i=count-1;i>=0;i--)if(tick-recent[i].last>60){
            Contact old=recent[i];
            old.key=null;
            recent[i]=recent[--count];
            recent[count]=old;
        }
    }
    private Contact find(Object key){
        for(int i=0;i<count;i++)if(recent[i].key==key)return recent[i];
        if(recent==null||count==recent.length){
            Contact[] array=new Contact[count==0?8:2*count];
            if(count!=0)System.arraycopy(recent,0,array,0,count);
            recent=array;
        }
        if(recent[count]==null)recent[count]=new Contact();
        Contact c=recent[count++];
        c.key=key;c.first=tick;
        return c;
    }
    void contact(Object key,double closing){
        if(!enabled)return;
        Contact c=find(key);
        c.last=tick;
        if(c.first==tick)speed=max(speed,closing);
    }

    // Add signed physical impulses only. Opposite pushes cancel. Solver
    // corrections, strokes and water drag do not throw people overboard.
    void impulse(Object key,double x,double y,double z){
        if(!enabled||find(key).first!=tick)return;
        jx+=x;
        jy+=y;
        jz+=z;
    }
    void finishImpact(double dt){
        double j2=jx*jx+jy*jy+jz*jz;
        if(dt>0&&j2>0)acceleration=max(acceleration,sqrt(j2)/(owner.mass()*dt));
        jx=jy=jz=0;
    }

    // A trunk breaking the surface can appear both in WoodFlow and in
    // the rigid solver. Charge a given tube once, preferring the impact.
    void timber(Object key,int tube,double closing,double joules){
        contact(key,closing);
        Contact c=find(key);
        if(tube==0)c.port+=joules;
        else c.starboard+=joules;
    }
    void hardContact(Object key,double right){
        Contact c=find(key);
        if(right==0)c.port=0;
        if(right==1)c.starboard=0;
    }
    void finishSupports(){
        for(int i=0;i<count;i++){
            Contact c=recent[i];
            if(c.port>0)add(c.port,0);
            if(c.starboard>0)add(c.starboard,1);
            c.port=c.starboard=0;
        }
    }

    void snapshot(Snapshot s,Object[] supports){
        tick=s.i(tick);
        speed=s.d(speed);
        enabled=s.b(enabled);
        s.doubles(loss);
        if(s.reading){
            acceleration=jx=jy=jz=0;
            count=0;
            dirty=true;
            apply();
        }
        int total=s.i(count);
        if(total<0||total>2048)throw Snapshot.invalid();
        for(int n=0;n<total;n++){
            int index=-1;
            if(!s.reading)for(int k=0;k<supports.length;k++)if(recent[n].key==supports[k]){index=k;break;}
            index=s.i(index);
            int first=s.i(s.reading?0:recent[n].first),last=s.i(s.reading?0:recent[n].last);
            if(s.reading&&index>=0&&index<supports.length&&supports[index]!=null){
                Contact c=find(supports[index]);c.first=first;c.last=last;
            }
        }
    }
}
