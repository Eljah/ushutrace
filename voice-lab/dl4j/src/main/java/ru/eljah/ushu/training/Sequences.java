package ru.eljah.ushu.training;

import java.io.*;
import java.nio.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.GZIPInputStream;
import static ru.eljah.ushu.training.Pretrain.Row;
import static ru.eljah.ushu.training.Corpus.*;
import static java.nio.charset.StandardCharsets.US_ASCII;
import static java.nio.ByteOrder.LITTLE_ENDIAN;

/** Recompute embeddings from acoustic windows after changing the two recurrent layers. */
final class Sequences {
    private final Gru net;
    private final boolean whole, train;
    private final Model model;
    private final List<String> labels;
    private final List<Row> queue=new ArrayList<>();
    private final List<float[]> embeddings=new ArrayList<>();
    private final ByteArrayOutputStream classes=new ByteArrayOutputStream();
    private final BitSet old=new BitSet();

    private Sequences(Path root, Model model, String part) throws IOException {
        this.model=model;
        train=part.equals("train");
        whole=model.classes()==44;
        labels=Files.readAllLines(root.resolve("out/synthetic/whole-128.labels"));
        if(!model.labels.equals(labels.subList(0,model.classes()))) throw new IOException("Inconsistent vocabulary");
        net=new Gru(WIDTH,model.classes(),0);
        net.restore(model.base);
    }

    private void flush() {
        if(queue.isEmpty()) return;
        float[] rows=net.embed(Pretrain.batch(queue),false);
        for(int i=0;i<queue.size();i++) {
            float[] vector=new float[WIDTH+1];
            System.arraycopy(rows,i*WIDTH,vector,0,WIDTH);
            vector[WIDTH]=1;
            embeddings.add(vector);
        }
        queue.clear();
    }

    private void add(Row row, boolean original) {
        if (original) old.set(classes.size());
        classes.write(row.label());
        queue.add(row);
        if(queue.size()==96) flush();
    }

    private void load(Path file) throws IOException {
        try(var in=new GZIPInputStream(Files.newInputStream(file))) {
            ByteBuffer data=ByteBuffer.wrap(in.readNBytes(4_100_000)).order(LITTLE_ENDIAN);
            byte[] header=new byte[8];
            data.get(header);
            int n=data.getInt(), prior=data.getInt();
            if (!Arrays.equals(header,"USHTSEQ1".getBytes(US_ASCII)) || n<1 || n>680 || prior<0 || prior>n
                    || data.remaining()!=n*6005 || in.read()!=-1) throw new IOException("Corrupt file "+file);
            byte[] truth=new byte[n];
            float[] scale=new float[n];
            data.get(truth);
            for(int i=0;i<n;i++) scale[i]=data.getFloat();
            for(int i=0;i<n;i++) {
                int pos=data.position();
                if(!Float.isFinite(scale[i])||scale[i]<=0 || truth[i]<0 || truth[i]>=44)
                    throw new IOException("Invalid row "+i);
                String[] words=labels.get(truth[i]).split(" ");
                if(whole) data.position(pos+2000);
                for(int j=0;j<(whole?1:2);j++) {
                    float[][] x=new float[whole?100:50][40];
                    int a=whole ? 0 : 12, b=whole ? 100 : 37;
                    for(int t=a;t<b;t++) for(int k=0;k<40;k++) x[t][k]=scale[i]*data.get();
                    int target=whole || !train ? truth[i] : model.labels.indexOf(words[j%words.length]);
                    if(target<0) throw new IOException("Missing vocabulary entry");
                    add(new Row(x,target),i<prior);
                }
                data.position(pos+6000);
            }
        }
    }

    static Corpus features(Path root,Model model,String part) throws IOException {
        Sequences s=new Sequences(root,model,part);
        for(int i=0;i<(s.train ? 4 : 1);i++) s.load(root.resolve("dl4j/sequence/"+part+"-"+i+".gz"));
        if(s.train) {
            for (Row r:Transfer.loadMels(root,"train",949,s.whole)) s.add(r,true);
            for (Row r:Transfer.loadMels(root,"background",700,s.whole)) s.add(r,true);
        }
        s.flush();
        byte[] y=s.classes.toByteArray();
        boolean[] original=new boolean[y.length];
        for(int i=0;i<original.length;i++) original[i]=s.old.get(i);
        return new Corpus(s.embeddings.toArray(float[][]::new),y,original);
    }
}
