package ru.eljah.ushu.voice;

import com.badlogic.gdx.files.FileHandle;
import java.io.*;
import java.lang.reflect.Proxy;
import java.nio.*;
import java.nio.file.*;
import java.util.*;
import javax.sound.sampled.*;
import static ru.eljah.ushu.voice.LocalPhraseScorer.*;

/** Transfer learning on the three shipped, frozen GRUs. See ACTIONS.md. */
public final class TrainActions {
    static final Path ASSETS = Path.of("core/src/main/resources");
    static final com.badlogic.gdx.Files FILES = (com.badlogic.gdx.Files) Proxy.newProxyInstance(
        TrainActions.class.getClassLoader(), new Class[]{com.badlogic.gdx.Files.class},
        (p,m,a) -> new FileHandle(ASSETS.resolve((String)a[0]).toFile()));
    static final int N = INPUTS, K = ACTIONS;
    static final int COPIES = 5;
    record Sample(float[] x, int label) {}

    static short[] load(Path file) {
        try (var wav = AudioSystem.getAudioInputStream(file.toFile())) {
            var f = wav.getFormat();
            if (f.getSampleRate()!=16000 || f.getChannels()!=1 || f.getSampleSizeInBits()!=16
                    || f.isBigEndian() || !f.getEncoding().equals(AudioFormat.Encoding.PCM_SIGNED))
                throw new IllegalArgumentException(file.toString());
            byte[] bytes = wav.readAllBytes();
            short[] pcm = new short[bytes.length/2];
            ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(pcm);
            return pcm;
        } catch (Exception e) { throw new IllegalArgumentException(file.toString(), e); }
    }

    static short[] augment(short[] pcm, Random random) {
        double speed = .78 + .52*random.nextDouble(), echo = .25*random.nextDouble();
        int delay = 240 + random.nextInt(1200);
        double noise = 100*random.nextDouble();
        short[] y = new short[1+(int)((pcm.length-1)/speed)];
        for (int j=0; j<y.length; j++) {
            double t=j*speed;
            int i=(int)t;
            double x=pcm[i]+(t-i)*(pcm[Math.min(i+1,pcm.length-1)]-pcm[i]);
            if (j>=delay) x+=echo*y[j-delay];
            y[j]=(short)Math.round(Math.max(-32768, Math.min(32767, x + random.nextGaussian()*noise)));
        }
        return y;
    }

    static int family(int i) { return i < 26 ? i%2 : i < 38 ? 2 : i - 35; }
    static int index(Path file) { return Integer.parseInt(file.getFileName().toString().substring(0,3)); }
    static List<Path> corpus(Path dir) throws Exception {
        List<String> dict = Files.readAllLines(Path.of("voice-lab/lab/commands20.txt"));
        if(dict.size()!=PhraseEngine.CLASSES) throw new IllegalArgumentException("Incomplete dictionary");
        for(int i=0;i<dict.size();i++)
            if(!dict.get(i).toLowerCase(Locale.ROOT).equals(PhraseEngine.phrase(i)))
                throw new IllegalArgumentException(dict.get(i));
        try(var files = Files.walk(dir)) {
            List<Path> paths = files.filter(p -> p.toString().endsWith(".wav")).sorted().toList();
            if(paths.isEmpty() || paths.size()%dict.size()!=0) throw new IOException("Incomplete " + dir);
            for(int i=0;i<paths.size();i++) if(index(paths.get(i))!=i%dict.size()) throw new IOException("Missing WAV " + i);
            return paths;
        }
    }

    static byte[] export(double[][] w, double[] mean, double[] sd) {
        ByteBuffer b = ByteBuffer.allocate(8+4*K*(N+1)).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(N).putInt(K);
        double[] bias = new double[K];
        for(int k=0;k<K;k++) {
            bias[k]=w[k][N];
            for(int i=0;i<N;i++) {
                double value=w[k][i]/sd[i];
                b.putFloat((float)value);
                bias[k]-=mean[i]*value;
            }
        }
        for (double x:bias) b.putFloat((float)x);
        return b.array();
    }

    static byte[] fit(List<Sample> data) {
        // Multinomial logistic regression on normalized hidden states. Fold the
        // training-only normalization into the exported affine layer.
        double[] mean=new double[N], sd=new double[N];
        for(Sample s:data) for(int i=0;i<N;i++) mean[i]+=s.x[i]/(double)data.size();
        for(Sample s:data) for(int i=0;i<N;i++) sd[i]+=Math.pow(s.x[i]-mean[i],2)/data.size();
        for(int i=0;i<N;i++) sd[i]=Math.max(.03,Math.sqrt(sd[i]));
        for(Sample s:data) for(int i=0;i<N;i++) s.x[i]=(float)((s.x[i]-mean[i])/sd[i]);
        double[][] w=new double[K][N+1];
        Random random=new Random(19301);
        double[] z=new double[K];
        for(int epoch=0; epoch<48; epoch++) {
            Collections.shuffle(data,random);
            double lr=.002/(1+.08*epoch);
            for(Sample s:data) {
                double max=Double.NEGATIVE_INFINITY, sum=0;
                for(int k=0;k<K;k++) {
                    z[k]=w[k][N];
                    for(int i=0;i<N;i++) z[k]+=s.x[i]*w[k][i];
                    max=Math.max(max,z[k]);
                }
                for(int k=0;k<K;k++) sum+=z[k]=Math.exp(z[k]-max);
                for(int k=0;k<K;k++) {
                    double grad=lr*(z[k]/sum-(s.label==k?1:0));
                    for(int i=0;i<N;i++) w[k][i]-=grad*s.x[i]+lr*.002*w[k][i];
                    w[k][N]-=grad;
                }
            }
        }
        return export(w,mean,sd);
    }

    public static void main(String[] args) throws Exception {
        var paths=corpus(Path.of(args[0],"train"));
        if(paths.size()!=12*PhraseEngine.CLASSES) throw new IOException("Expected four eSpeak and eight Silero variants");
        var empty=ByteBuffer.allocate(8+4*K*(N+1)).order(ByteOrder.LITTLE_ENDIAN);
        var model=new LocalPhraseScorer(FILES,empty.putInt(N).putInt(K).array());
        var examples=new Sample[paths.size()*COPIES];
        java.util.stream.IntStream.range(0,paths.size()).parallel().forEach(n->{
            Path file=paths.get(n);
            short[] original=load(file);
            Random random=new Random(1372+n);
            for(int i=0;i<COPIES;i++) {
                float[] x=new float[N];
                model.scores(i==0?original:augment(original,random),x);
                examples[n*COPIES+i]=new Sample(x,family(index(file)));
            }
        });
        Files.write(Path.of(args[1]),fit(Arrays.asList(examples)));
        System.out.println(paths.size()+" files, "+examples.length+" training examples, "+K*(N+1)+" parameters");
    }
}
