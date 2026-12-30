package ru.eljah.ushu;

import static java.lang.Math.*;
import ru.eljah.ushu.sim.Snapshot;

/**
 * One skipper's notebook. The only feedback is what can be seen from the
 * boat: paddle starts, elapsed time and progress along the bank. Even a late
 * response to an earlier order can be mistaken for a fresh one.
 */
final class PacePractice {
    private static final int BLOCK=30*60, TIMEOUT=75;
    private final int[] pending=new int[6],wait=new int[6],starts=new int[6],bias=new int[6];
    private final double[] latency=new double[6],score=new double[3];
    private final int[] samples=new int[3];
    private int random,active,attributed,level,elapsed,calls,answers,delay,blocks;
    private int work,rest;
    private double progress,firstHalf,strain;
    PacePractice(int seed){
        random=seed^0x36cd76fb;
        if(random==0)random=1;
        for(int i=0;i<6;i++)bias[i]=pick(9);
        level=pick(3);
        planRest();
    }
    private int pick(int n){
        random^=random<<13;
        random^=random>>>17;
        random^=random<<5;
        return (random>>>1)%n;
    }
    private double noise(){return pick(2001)*.001-1;}
    private double timing(int i){return starts[i]/(starts[i]+1800.);}
    private double judgement(){return blocks/(blocks+90.);}
    int intensity(){return level;}
    int paceSkill(){return (int)(100*judgement());}
    int rhythmSkill(){
        double sum=0;
        for(int i=0;i<6;i++)sum+=timing(i);
        return (int)(100*sum/6);
    }
    boolean expecting(int i){return pending[i]>0;}
    boolean hesitating(int i){return wait[i]>0;}
    void called(int i,boolean open){
        pending[i]=1;
        if(open){calls++;attributed|=1<<i;}
    }
    void reset(){
        for(int i=0;i<6;i++)pending[i]=wait[i]=0;
        active=0;
        discardBlock();
    }
    private void discardBlock(){
        elapsed=calls=answers=delay=attributed=0;
        progress=firstHalf=0;
    }

    void observe(int moving,boolean open,double metres){
        for(int i=0;i<6;i++){
            int bit=1<<i;
            if(wait[i]>0)wait[i]--;
            if((moving&bit)!=0){
                if(pending[i]!=0&&(active&bit)==0){
                    latency[i]+= (pending[i]-latency[i])/(1+min(starts[i],32));
                    starts[i]++;
                    if((attributed&bit)!=0){answers++;delay+=pending[i];}
                }
                pending[i]=0;
            }else if((active&bit)!=0){
                // A novice often leaves one person idle for another beat.
                // With practice anticipate that person's observed response.
                double skill=timing(i);
                int lapse=pick(1000)<140*(1-skill)?18+pick(32):0;
                wait[i]=(int)((bias[i]+pick(14)+lapse)*(1-skill)+skill*max(0,20-latency[i]));
            }else if(pending[i]!=0&&++pending[i]>TIMEOUT)pending[i]=0;
            if(pending[i]==0)attributed&=~bit;
        }
        active=moving;
        if(!open)return;
        progress+=metres;
        if(++elapsed==BLOCK/2)firstHalf=progress;
        if(elapsed<BLOCK)return;
        if(answers>=12){
            // Discount sluggish, unanswered calls and lost way late in a run.
            // A bend, a distracted paddler or a changing current can fool us.
            double loss=max(0,2*firstHalf-progress)/15;
            double missed=1-answers/(double)calls;
            strain=min(1,.5*loss+1.6*missed+max(0,delay/(double)answers-15)/32);
            double reward=progress/30-.9*strain;
            score[level]+=(reward-score[level])/min(12,++samples[level]);
            blocks++;
            int best=0;
            for(int i=1;i<3;i++)if(score[i]>score[best])best=i;
            level=pick(1000)<950*judgement()?best:pick(3);
        }
        discardBlock();
    }

    // Separate timing mistakes from the ability to recognise a turn.
    int interval(){
        double error=1-rhythmSkill()*.01;
        return 12-2*(level-1)+(int)(error*(2+7*noise()))+(pick(1000)<90*error?8+pick(18):0);
    }
    boolean confused(){return pick(1000)<65*(1-rhythmSkill()*.01);}
    double force(double desired){
        return max(.72,min(1.35,desired+.105*(level-1)+(.11-.08*judgement())*noise()));
    }
    double reach(int i,double desired){
        return max(.48,min(2.76,desired+.22*(level-1)+(.42-.33*timing(i))*noise()));
    }
    int workTicks(){return work;}
    int restTicks(){return rest;}
    void planRest(){
        double skill=judgement(),estimate=strain*skill+(1-skill)*pick(1001)*.001;
        work=(int)(60*(155-72*estimate+(1-skill)*31*noise()));
        rest=(int)(60*(12+19*estimate+(1-skill)*7*noise()));
    }

    void snapshot(Snapshot s){
        s.ints(pending);s.ints(wait);s.ints(starts);s.ints(bias);s.doubles(latency);
        s.doubles(score);s.ints(samples);
        random=s.i(random);active=s.i(active);attributed=s.i(attributed);level=s.i(level);
        elapsed=s.i(elapsed);calls=s.i(calls);answers=s.i(answers);delay=s.i(delay);blocks=s.i(blocks);
        work=s.i(work);rest=s.i(rest);
        progress=s.d(progress);firstHalf=s.d(firstHalf);strain=s.d(strain);
        if(random==0||level<0||level>2||elapsed<0||elapsed>=BLOCK||answers<0||answers>calls||
                blocks<0||work<=0||rest<=0||!(strain>=0&&strain<=1))throw Snapshot.invalid();
        for(int i=0;i<6;i++)if(starts[i]<0||pending[i]<0||pending[i]>TIMEOUT||wait[i]<0)throw Snapshot.invalid();
    }
}
