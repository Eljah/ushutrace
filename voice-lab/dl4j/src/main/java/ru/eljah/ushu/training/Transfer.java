package ru.eljah.ushu.training;

import java.io.*;
import java.nio.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.GZIPInputStream;
import static ru.eljah.ushu.training.Pretrain.*;
import ru.eljah.ushu.voice.CommandFeatures;
import static java.nio.charset.StandardCharsets.US_ASCII;
import static java.nio.ByteOrder.LITTLE_ENDIAN;

/** Stage 2 uses the recurrent stack of the 35-class model. Stage 3 retains the first 15 logits. */
final class Transfer {
    private final Random rng;
    private final String stage;
    private final Path root, results;
    private final int classes, epochs;
    private final boolean whole, balanced, names;
    private final List<Row> real, dev, negatives;
    private final List<String> labels;
    private final Gru net;
    private final Weighted training;
    private double best=-1;
    private int selected;

    static List<Row> loadMels(Path root, String split, int n, boolean pad) throws IOException {
        Path path=root.resolve("dl4j/mels/"+split+".gz");
        try (var stream=new GZIPInputStream(Files.newInputStream(path))) {
            ByteBuffer bb=ByteBuffer.wrap(stream.readNBytes(4_000_000)).order(LITTLE_ENDIAN);
            byte[] header=new byte[8];
            bb.get(header);
            if (!Arrays.equals(header,"USHTMEL1".getBytes(US_ASCII)) || bb.getInt()!=n
                    || bb.remaining()!=4001*n || stream.read()!=-1) throw new IOException("Invalid mel batch "+path);
            byte[] labels=new byte[n];
            bb.get(labels);
            FloatBuffer fb=bb.asFloatBuffer();
            List<Row> rows=new ArrayList<>();
            for (int i=0;i<n;i++) {
                float[][] a=new float[pad ? 100 : 50][40];
                int start=pad ? 37 : 12;
                for (int t=0;t<25;t++) fb.get(a[start+t]);
                if (labels[i]<0 || labels[i]>=15) throw new IOException("Unexpected mel class");
                rows.add(new Row(a,labels[i]));
            }
            return rows;
        }
    }

    static final class Weighted {
        final double[] cum;

        Weighted(List<Row> rows,double exponent) {
            int[] count=new int[44];
            for(Row row:rows) count[row.label()]++;
            cum=new double[rows.size()];
            double total=0;
            for(int i=0;i<rows.size();i++) cum[i]=total+=Math.pow(count[rows.get(i).label()],-exponent);
        }

        int draw(Random rng) {
            int i=Arrays.binarySearch(cum,rng.nextDouble()*cum[cum.length-1]);
            return i>=0 ? i : -1-i;
        }
    }

    private Transfer(Path root,Path results,String stage,int epochs) throws IOException {
        if (epochs<1) throw new IllegalArgumentException("Invalid epoch count");
        this.stage=stage;
        this.root=root;
        this.results=results;
        this.epochs=epochs;
        names=stage.equals("names");
        whole=stage.equals("whole");
        balanced=stage.equals("balanced");
        if(!names && !Corpus.MODELS.contains(stage)) throw new IllegalArgumentException("Unknown stage");
        classes=names ? 15 : whole ? 44 : 18;
        int seed=whole ? 4628 : 1807;
        rng=new Random(seed);
        labels=Files.readAllLines(root.resolve("out/synthetic/whole-128.labels")).subList(0,classes);
        Files.createDirectories(results);
        Path base=results.resolve((names ? "commands" : "names")+"-128.bin");
        if (!names && !Files.readAllLines(results.resolve("names-128.labels")).equals(labels.subList(0,15)))
            throw new IOException("Names vocabulary changed");
        net=new Gru(128,classes,seed);
        net.transfer(Files.readAllBytes(base),names ? 35 : 15,!names);
        real=loadMels(root,"train",949,whole);
        dev=loadMels(root,"dev",189,whole);
        negatives=loadMels(root,"background",700,whole);
        training=new Weighted(real,names ? .65 : whole ? .5 : .42);
        Files.writeString(results.resolve(stage+"-128.labels"),String.join("\n",labels)+"\n");
    }

    private void report(int epoch,double loss,Metrics metrics,double singles,double phrases) throws IOException {
        double score=names ? metrics.macro() : whole
                ? .30*metrics.correct()/metrics.total()+.20*singles+.50*phrases
                : .55*metrics.macro()+.10*singles+.35*phrases;
        if (score>best) {
            best=score;
            selected=epoch+1;
            Files.write(results.resolve(stage+"-128.bin"),net.encode());
        }
        System.out.printf(Locale.ROOT,"%s epoch %d train %.5f dev %s singles %.5f calls %.5f best %d%n",
                stage,epoch+1,loss,metrics,singles,phrases,selected);
    }

    private double rate(int epoch,double max,double floor) {
        return max*(floor+(1-floor)*Math.pow(Math.cos(epoch*Math.PI/(2*epochs)),2));
    }

    private void names() throws Exception {
        for(int e=0;e<epochs;e++) {
            double loss=0;
            for(int done=0; done<real.size();done+=96) {
                List<Row> examples=new ArrayList<>();
                for(int j=0;j<Math.min(96,real.size()-done);j++) examples.add(real.get(training.draw(rng)));
                loss+=examples.size()*net.run(batch(examples),examples.stream().mapToInt(Row::label).toArray(),true).loss();
                net.step(rate(e,.0028,.12));
            }
            report(e,loss/real.size(),evaluate(net,dev,classes),0,0);
        }
    }

    static void train(Path root,Path results,String stage,int epochs) throws Exception {
        Transfer run=new Transfer(root,results,stage,epochs);
        if(run.names) run.names(); else run.synthetic();
    }

    private final List<Row[]> synthesized = new ArrayList<>();
    private final List<Row> singleDev = new ArrayList<>(), pairDev = new ArrayList<>();

    private int label(String word) {
        int pos=labels.indexOf(word);
        if (pos<0) throw new IllegalArgumentException(word);
        return pos;
    }

    private void recordings() throws Exception {
        List<String> lines=Files.readAllLines(root.resolve("speech/clips.tsv"));
        int trainingClips=0, devClips=0;
        for(String line:lines.subList(1,lines.size())) {
            String[] parts=line.split("\t");
            if(parts[0].equals("test")) continue;
            boolean fit=parts[0].equals("train");
            if(!fit && !parts[0].equals("dev")) throw new IOException("Unexpected partition");
            if(fit) trainingClips++; else devClips++;
            String text=parts[1].toLowerCase(Locale.ROOT);
            if (parts[2].contains("/ru_")) {
                if (!text.equals("ильдар")) throw new IOException("Wrong Russian name");
                text="илдар";
            }
            Path path=root.resolve(parts[2]).normalize();
            if(!path.startsWith(root.resolve("cache").normalize())) throw new IOException("Invalid clip path");
            String hash=HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(path)));
            if(!hash.equals(parts[5])) throw new IOException("Changed WAV: "+path);
            float[] audio=CommandFeatures.audio(path);
            int[] centers=CommandFeatures.centers(audio);
            String[] words=text.split(" ");
            int windows=whole ? 1 : words.length;
            for (int i=0;i<windows;i++) {
                int target=label(whole ? text : words[i]);
                int center=centers[whole || words.length==1 ? 2 : i];
                int[] jitter=whole || !fit ? new int[]{0} : new int[]{0,-800,800};
                Row[] aug=new Row[jitter.length];
                for(int j=0;j<aug.length;j++)
                    aug[j]=new Row(CommandFeatures.window(audio,center+jitter[j],whole),target);
                if(fit) synthesized.add(aug);
                else (words.length==1 ? singleDev : pairDev).add(aug[0]);
            }
        }
        if(trainingClips!=670 || devClips!=180 || singleDev.size()!=76 || pairDev.size()!=(whole ? 104 : 208))
            throw new IOException("Unexpected clips or vocabulary");
    }

    private static float[][] predict(Gru model,List<Row> rows,int outputs) {
        float[][] values=new float[rows.size()][outputs];
        for(int i=0;i<rows.size();i+=96) {
            var batch=rows.subList(i,Math.min(i+96,rows.size()));
            float[] y=model.run(batch(batch),null,false).logits();
            for (int j=0;j<batch.size();j++) System.arraycopy(y,j*outputs,values[i+j],0,outputs);
        }
        return values;
    }

    private double calls() {
        float[][] logits=predict(net,pairDev,classes);
        int ok=0;
        for(int i=0;i<logits.length;i+=whole ? 1 : 2) {
            boolean correct=true;
            for(int j=i;j<i+(whole ? 1 : 2);j++) {
                int best=0;
                for(int k=1;k<classes;k++) if(logits[j][k]>logits[j][best]) best=k;
                correct&=best==pairDev.get(j).label();
            }
            if(correct) ok++;
        }
        return ok/104.;
    }

    private void synthetic() throws Exception {
        recordings();
        float[][] teacher=null;
        if(!whole) {
            Gru names=new Gru(128,15,1807);
            names.restore(Files.readAllBytes(results.resolve("names-128.bin")));
            teacher=predict(names,real,15);
        }
        var syntheticWeights=new Weighted(synthesized.stream().map(a->a[0]).toList(),balanced ? 1 : .42);
        for(int epoch=0;epoch<epochs;epoch++) {
            double loss=0;
            int batches=whole ? (synthesized.size()+63)/64 : 16;
            if(whole) Collections.shuffle(synthesized,rng);
            for(int i=0;i<batches;i++) {
                List<Row> group=new ArrayList<>();
                float[][] target=whole ? null : new float[56][];
                for(int j=0;j<(whole ? 48 : 56);j++) {
                    int r=training.draw(rng);
                    group.add(real.get(r));
                    if(!whole) target[j]=teacher[r];
                }
                int shift=whole ? rng.nextInt(9)-4 : 0;
                for (int j=0;j<(balanced ? 42 : 64);j++) {
                    int s=whole ? i*64+j : syntheticWeights.draw(rng);
                    if(s>=synthesized.size()) break;
                    Row[] options=synthesized.get(s);
                    if(!whole) group.add(options[rng.nextInt(options.length)]);
                    else {
                        Row src=options[0];
                        float[][] mel=new float[100][40];
                        int band=rng.nextInt(37);
                        for (int t=0;t<100;t++) {
                            int prev=(100+t-shift)%100;
                            for(int k=0;k<40;k++)
                                if(k<band || k>=band+3) mel[t][k]=(float)(src.mel()[prev][k]+.04*rng.nextGaussian());
                        }
                        group.add(new Row(mel,src.label()));
                    }
                }
                for (int j=0;j<(balanced ? 30 : 12);j++) group.add(negatives.get(rng.nextInt(negatives.size())));
                loss+=net.run(batch(group),group.stream().mapToInt(Row::label).toArray(),true,target,balanced).loss();
                net.step(whole ? rate(epoch,.003,.15) : rate(epoch,.0015,.13));
            }
            double singles=evaluate(net,singleDev,classes).correct()/(double)singleDev.size();
            report(epoch,loss/batches,evaluate(net,dev,classes),singles,calls());
        }
    }
}
