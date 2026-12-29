package ru.eljah.ushu.training;

import ru.eljah.ushu.voice.CommandFeatures;
import java.io.IOException;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import static java.nio.charset.StandardCharsets.UTF_8;

/** First stage of the experiment, 35 isolated words with no pretrained checkpoint. */
final class Pretrain {
    record Row(float[][] mel, int label) {}
    record Metrics(int correct, int total, double macro) {}

    static String key(String speaker) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(("ushut-v1:"+speaker).getBytes(UTF_8)));
        } catch (java.security.NoSuchAlgorithmException e) { throw new AssertionError(e); }
    }

    static String speaker(Path file) {
        String s = file.getFileName().toString();
        return s.substring(0,s.length()-4);
    }

    static float[][] batch(List<Row> rows) {
        float[][] a=new float[rows.get(0).mel.length][rows.size()*40];
        for (int i=0;i<rows.size();i++) for (int t=0;t<a.length;t++)
            System.arraycopy(rows.get(i).mel[t],0,a[t],i*40,40);
        return a;
    }

    static Metrics evaluate(Gru net,List<Row> data,int classes) {
        int[] correct = new int[classes], counts = new int[classes];
        for (int i=0;i<data.size();i+=96) {
            var rows=data.subList(i,Math.min(i+96,data.size()));
            float[] z=net.run(batch(rows),null,false).logits();
            for (int j=0;j<rows.size();j++) {
                int target=rows.get(j).label, winner=0, off=j*classes;
                for (int k=1;k<classes;k++) if (z[off+k]>z[off+winner]) winner=k;
                counts[target]++;
                if(winner==target) correct[target]++;
            }
        }
        return new Metrics(Arrays.stream(correct).sum(),data.size(),
                java.util.stream.IntStream.range(0,classes).filter(i->counts[i]>0)
                .mapToDouble(i->(double)correct[i]/counts[i]).average().orElseThrow());
    }

    static void train(Path root,Path out,int epochs) throws Exception {
        if(epochs<1) throw new IllegalArgumentException("Need at least one epoch");
        List<Path> files;
        try(var stream=Files.walk(root,2)) {
            files=stream.filter(p->p.toString().endsWith(".wav")).sorted().toList();
        }
        var speakers=files.stream().map(Pretrain::speaker).distinct().sorted(Comparator.comparing(Pretrain::key)).toList();
        var labels=files.stream().map(p->p.getParent().getFileName().toString()).distinct().sorted().toList();
        if(speakers.size()!=153 || labels.size()!=35) throw new IOException("Use ISSAI's tatar-speech-commands archive");
        List<Row> train=new ArrayList<>(), dev=new ArrayList<>(), test=new ArrayList<>();
        for(Path file:files) {
            int j=speakers.indexOf(speaker(file));
            var group=j<30 ? test : j<46 ? dev : train;
            group.add(new Row(CommandFeatures.read(file),labels.indexOf(file.getParent().getFileName().toString())));
        }
        if(train.size()!=2472 || dev.size()!=358 || test.size()!=715) throw new IOException("Unexpected split");
        int n=labels.size();
        var net=new Gru(128,n,1807);
        Random sampler=new Random(1807);
        Files.createDirectories(out);
        Files.writeString(out.resolve("commands-128.labels"),String.join("\n",labels)+"\n");
        Path checkpoint=out.resolve("commands-128.bin");
        double best=-1;
        int selected=-1;
        for(int epoch=0;epoch<epochs;epoch++) {
            Collections.shuffle(train,sampler);
            double rate=.0028*(.12+.88*Math.pow(Math.cos(epoch*Math.PI/(2*epochs)),2));
            double loss=0;
            for(int i=0;i<train.size();i+=96) {
                var rows=train.subList(i,Math.min(i+96,train.size()));
                loss+=rows.size()*net.run(batch(rows),rows.stream().mapToInt(Row::label).toArray(),true).loss();
                net.step(rate);
            }
            var metrics=evaluate(net,dev,n);
            if(metrics.macro>best) {
                best=metrics.macro;
                selected=epoch+1;
                Files.write(checkpoint,net.encode());
            }
            System.out.printf(Locale.ROOT,"epoch %d train CE %.5f dev %s best %d%n",epoch+1,loss/train.size(),metrics,selected);
        }
        net.restore(Files.readAllBytes(checkpoint));
        System.out.println("test best "+selected+" "+evaluate(net,test,n));
    }
}
