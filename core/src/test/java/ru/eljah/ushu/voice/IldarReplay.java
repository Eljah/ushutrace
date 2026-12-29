package ru.eljah.ushu.voice;
import java.io.*;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import com.badlogic.gdx.*;
import com.badlogic.gdx.files.FileHandle;

/** Replay the real game VAD, microphone queue, worker and crew mask. See voice-lab/ILDAR.md. */
public final class IldarReplay {
    static final String[] names={"Ләйсән","Булат","Аня","Егор","Илдар","Зилә"};
    static final BlockingQueue<Runnable> callbacks=new LinkedBlockingQueue<>();
    static final class Mic implements Microphone {
        Listener listener;
        @Override public void start(Listener l){listener=l;}
        @Override public void stop(){listener=null;}
    }
    final Mic mic=new Mic();
    final Voice voice=new Voice(mic,null);
    final LocalPhraseEngine local=new LocalPhraseEngine();
    final int mode;
    final ArrayList<String> answers=new ArrayList<>();
    int submits;
    String leader,second;
    double cost,gap;
    IldarReplay(int mode) throws Exception {
        this.mode=mode;
        voice.setNames(names);
        voice.useEngine(local,mode);
        voice.listen();
        long until=System.nanoTime()+10_000_000_000L;
        while(!local.ready()&&!local.failed()&&System.nanoTime()<until)Thread.sleep(1);
        if(!local.ready() || local.failed())throw new IllegalStateException("Engine failed: "+voice.status());
        if(!voice.label(8).equals("Илдар алга") || !voice.label(9).equals("Илдар табан"))
            throw new IllegalStateException("Unexpected crew order");
    }
    void feed(short[] signal) throws Exception{
        short[] chunk=new short[320];
        submits=0;answers.clear();
        leader=second="-";cost=gap=Double.NaN;
        for(int i=0;i+320<=signal.length;i+=320){
            System.arraycopy(signal,i,chunk,0,320);
            mic.listener.samples(chunk,320);
            int command=voice.update();
            if(command>=0)throw new IllegalStateException("Unexpected stale callback");
            if(voice.status().equals("Распознаю…")){
                Runnable r=callbacks.poll(8,TimeUnit.SECONDS);
                if(r==null)throw new IllegalStateException("Timeout");
                r.run();
                command=voice.update();
                if(command>=0)answers.add(voice.label(command));
                if(voice.candidate()>=0){
                    leader=voice.label(voice.candidate());
                    second=voice.label(voice.runnerUp());
                    cost=voice.cost(voice.candidate());
                    gap=voice.cost(voice.runnerUp())-cost;
                }
                submits++;
            }
            if(!voice.active())throw new IllegalStateException(voice.status());
        }
    }
    static short[] signal(DataInputStream in) throws Exception {
        int n=in.readInt();
        if(n<=0||n>16000*60)throw new IllegalArgumentException("Invalid duration");
        short[] data=new short[n+16000];
        for(int i=0;i<n;i++)data[5600+i]=in.readShort();
        return data;
    }
    void commands(String file, String manifest, String tag) throws Exception {
        try(DataInputStream in=new DataInputStream(new BufferedInputStream(new FileInputStream(file)));
                BufferedReader list=new BufferedReader(new InputStreamReader(new FileInputStream(manifest),StandardCharsets.UTF_8))){
            int n=in.readInt();
            for(int k=0;k<n;k++){
                String[] row=list.readLine().split("\\t");
                int pos=Integer.parseInt(row[1]);
                short[] signal=signal(in);
                if(!row[0].equals(tag)||pos>=24||pos>=12&&pos<18||pos<12&&mode==6)continue;
                int expected=pos<12?pos:pos-6;
                if(!voice.label(expected).equalsIgnoreCase(row[2]))throw new IllegalStateException("Labels mismatched: "+k);
                feed(signal);
                String target=voice.label(expected);
                String actual=answers.size()==0?"-":String.join("|",answers);
                System.out.printf(Locale.ROOT,"%s\t%d\t%s\t%s\t%s\t%s\t%s\t%.6f\t%.6f\t%d%n",tag,mode,row[3],target,actual,leader,second,cost,gap,submits);
            }
            if(in.read()!=-1||list.readLine()!=null)throw new IllegalStateException("Data out of alignment");
        }finally{ voice.dispose(); }
    }
    // Match previous non-command protocol: independent Endpoint per recording; same scores for both crew sizes.
    static void background(String file,String tag,LocalPhraseScorer scorer) throws Exception {
        Voice voice=new Voice(null,null);
        voice.setNames(names);
        PhraseChoice choice=new PhraseChoice();
        choice.map(voice);
        short[] block=new short[160];
        ArrayList<String> a=new ArrayList<>(),b=new ArrayList<>();
        try(DataInputStream in=new DataInputStream(new BufferedInputStream(new FileInputStream(file)))){
            int n=in.readInt();
            for(int k=0;k<n;k++){
                short[] signal=signal(in);
                Endpoint vad=new Endpoint(true);a.clear();b.clear();
                int submits=0;
                for(int i=0;i+160<=signal.length;i+=160){
                    System.arraycopy(signal,i,block,0,160);
                    int len=vad.accept(block);if(len<=0)continue;
                    submits++;
                    double[] scores=scorer.scores(Arrays.copyOf(vad.speech,len));
                    int x=choice.choose(scores,6); if(x>=0)a.add(voice.label(x));
                    x=choice.choose(scores,18); if(x>=0)b.add(voice.label(x));
                }
                for(int mode:new int[]{6,18}){
                    List<String> labels=mode==6?a:b;
                    String actual=labels.isEmpty()?"-":String.join("|",labels);
                    System.out.printf("%s\t%d\t%d\t-\t%s\t-\t-\tNaN\tNaN\t%d%n",tag,mode,k,actual,submits);
                }
            }
            if(in.read()!=-1)throw new IllegalStateException("Trailing data");
        }
    }
    public static void main(String[] args)throws Exception{
        Gdx.files=(Files)Proxy.newProxyInstance(Files.class.getClassLoader(),new Class<?>[]{Files.class},
            (p,m,a)->new FileHandle(new File(args[0],new File((String)a[0]).getName())));
        Gdx.app=(Application)Proxy.newProxyInstance(Application.class.getClassLoader(),new Class<?>[]{Application.class},
            (p,m,a)->{ callbacks.add((Runnable)a[0]);return null; });
        System.out.println("set\tmode\tfile\texpected\taccepted\tleader\trunner_up\tcost\tgap\tsubmits");
        new IldarReplay(18).commands("cache/ildar/test.bin","cache/ildar/test.tsv","joined");
        for(int mode:new int[]{18,6})for(String tag:new String[]{"mms","extra"})
           new IldarReplay(mode).commands("cache/ildar/pcm.bin","cache/ildar/list.tsv",tag);
        LocalPhraseScorer scorer=new LocalPhraseScorer(Gdx.files);
        for(String tag:new String[]{"xsid","real"})background("cache/ildar/"+tag+".bin",tag,scorer);
    }
}
