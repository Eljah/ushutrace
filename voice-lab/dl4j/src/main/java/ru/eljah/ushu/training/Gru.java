package ru.eljah.ushu.training;

import java.nio.*;
import java.util.*;
import org.nd4j.linalg.factory.Nd4j;
import org.nd4j.linalg.learning.GradientUpdater;
import org.nd4j.linalg.learning.config.Adam;
import static org.bytedeco.openblas.global.openblas.*;

/** Reset-after GRU in the same order as the game, fully unrolled backpropagation through time.
 * Consecutive examples occupy adjacent rows within each step. OpenBLAS is ND4J's CPU backend.
 */
final class Gru {
    private final float smoothing;
    private final int width, classes;
    private final Layer low, high;
    private final Random random;
    private float[][] middle, mask;
    private final Adam adam = new Adam(.0028);
    private final GradientUpdater<?> update;
    private int iteration;

    static final class Param {
        final float[] w, g;
        Param(int length, int fanIn, Random rng) {
            w = new float[length]; g = new float[length];
            float scale = (float)(1 / Math.sqrt(fanIn));
            for (int i=0; i<length; i++) w[i] = (2*rng.nextFloat()-1) * scale;
        }
    }
    final List<Param> params = new ArrayList<>();
    private final Param w, b;
    private final float[] gradient;

    private Param add(int count, int fanIn) {
        Param p = new Param(count, fanIn, random);
        params.add(p);
        return p;
    }

    Gru(int width, int classes, long seed) {
        this.width = width;
        this.classes = classes;
        smoothing = classes==18 || classes==44 ? .02f : .025f;
        random = new Random(seed);
        low = new Layer(40);
        high = new Layer(width);
        w = add(width*classes, width);
        b = add(classes, width);
        gradient = new float[params.stream().mapToInt(p -> p.w.length).sum()];
        update = adam.instantiate(Nd4j.zeros(1, adam.stateSize(gradient.length)), true);
    }

    private static void product(float[] a, float[] b, float[] dst, int batch, int input, int output) {
        cblas_sgemm(CblasRowMajor,CblasNoTrans,CblasTrans,batch,output,input,1,a,input,b,input,0,dst,output);
    }

    private static void back(float[] dy, float[] x, Param weight, float[] dx, int rows, int input, int output) {
        cblas_sgemm(CblasRowMajor,CblasTrans,CblasNoTrans,output,input,rows,1,dy,output,x,input,1,weight.g,input);
        if (dx != null)
            cblas_sgemm(CblasRowMajor,CblasNoTrans,CblasNoTrans,rows,input,output,1,dy,output,weight.w,input,1,dx,input);
    }

    private static float sigmoid(float x) { return (float)(1 / (1 + Math.exp(-x))); }

    private final class Layer {
        final int input;
        final Param wi, wh, bi, bh;
        float[][] h, gate, rec;
        Layer(int input) {
            this.input = input;
            wi = add(3*width*input,width);
            wh = add(3*width*width,width);
            bi = add(3*width,width);
            bh = add(3*width,width);
        }

        float[][] forward(float[][] x, int n) {
            int length = x.length;
            h = new float[length+1][n*width];
            gate = new float[length][3*n*width];
            rec = new float[length][3*n*width];
            float[][] out = new float[length][];
            for (int t=0;t<length;t++) {
                float[] q = gate[t], u = rec[t], prev = h[t], next = h[t+1];
                product(x[t],wi.w,q,n,input,3*width);
                product(prev,wh.w,u,n,width,3*width);
                for (int e=0; e<n; e++) {
                    for (int j=0;j<width;j++) {
                        int a=e*3*width+j, i=e*width+j;
                        float r = sigmoid(q[a]+bi.w[j]+u[a]+bh.w[j]);
                        float z = sigmoid(q[a+width]+bi.w[j+width]+u[a+width]+bh.w[j+width]);
                        float hh = u[a+2*width]+bh.w[j+2*width];
                        float candidate = (float)Math.tanh(q[a+2*width]+bi.w[j+2*width]+r*hh);
                        q[a]=r; q[a+width]=z; q[a+2*width]=candidate;
                        u[a+2*width]=hh;
                        next[i]=candidate + z*(prev[i]-candidate);
                    }
                }
                out[t] = next;
            }
            return out;
        }

        float[][] backward(float[][] x, float[][] dy, int n, boolean needInput) {
            float[][] dx = needInput ? new float[x.length][n*input] : null;
            float[] d = new float[n*width], next = new float[n*width];
            for (int t=x.length-1;t>=0;t--) {
                float[] q=gate[t], u=rec[t], prev=h[t];
                for (int e=0;e<n;e++) {
                    for (int j=0;j<width;j++) {
                        int a=e*3*width+j, i=e*width+j;
                        float r=q[a], z=q[a+width], c=q[a+2*width], sum=d[i]+dy[t][i];
                        float dc = sum*(1-z)*(1-c*c);
                        q[a]=u[a]=dc*u[a+2*width]*r*(1-r);
                        q[a+width]=u[a+width]=sum*(prev[i]-c)*z*(1-z);
                        q[a+2*width]=dc;
                        u[a+2*width]=dc*r;
                        next[i]=sum*z;
                    }
                    for (int j=0; j<3*width; j++) {
                        bi.g[j]+=q[e*3*width+j];
                        bh.g[j]+=u[e*3*width+j];
                    }
                }
                back(q,x[t],wi,needInput ? dx[t] : null,n,input,3*width);
                back(u,prev,wh,next,n,width,3*width);
                float[] tmp = next; next=d; d=tmp;
            }
            return dx;
        }
    }

    record Output(float[] logits, double loss) {}

    /** Null labels skip BPTT. Dropout is used only during training. */
    Output run(float[][] x, int[] labels, boolean dropout) {
        return run(x, labels, dropout, null, false);
    }

    float[] embed(float[][] x, boolean dropout) {
        int n = x[0].length / 40;
        for (Param p : params) Arrays.fill(p.g, 0);
        middle = low.forward(x,n);
        mask = dropout ? new float[x.length][n*width] : null;
        if (dropout) for (int t=0; t<x.length; t++) {
            middle[t] = middle[t].clone();
            for (int i=0; i<n*width;i++) {
                mask[t][i]=random.nextFloat()<.17f ? 0 : 1/.83f;
                middle[t][i]*=mask[t][i];
            }
        }
        float[][] top=high.forward(middle,n);
        float[] pooled=new float[n*width];
        for (float[] row:top) for (int i=0; i<row.length;i++) pooled[i]+=row[i]/x.length;
        return pooled;
    }

    Output run(float[][] x, int[] labels, boolean dropout, float[][] teacher, boolean balanced) {
        int n=x[0].length/40;
        float[] pooled=embed(x,dropout), logits=new float[n*classes];
        product(pooled,w.w,logits,n,width,classes);
        for (int i=0;i<logits.length;i++) logits[i]+=b.w[i%classes];
        if (labels==null) return new Output(logits,Double.NaN);
        double loss = 0;
        float[] dl=new float[logits.length];
        for (int i=0;i<n;i++) {
            int off=i*classes;
            double max=Double.NEGATIVE_INFINITY,total=0;
            for (int j=0;j<classes;j++) max=Math.max(max,logits[off+j]);
            for (int j=0;j<classes;j++) total+=Math.exp(logits[off+j]-max);
            for (int j=0;j<classes;j++) {
                double target=(labels[i]==j ? 1-smoothing : 0) + smoothing/classes;
                double logP=logits[off+j]-max-Math.log(total);
                loss-=target*logP/n;
                dl[off+j]=(float)((Math.exp(logP)-target)/n);
            }
            if (teacher!=null && i<teacher.length) {
                int old=teacher[i].length;
                double strength=balanced ? .09 : .04;
                for (int j=0;j<old;j++) {
                    float diff=logits[off+j]-teacher[i][j];
                    loss+=strength*diff*diff/(teacher.length*old);
                    dl[off+j]+=2*strength*diff/(teacher.length*old);
                }
                if (balanced) {
                    int a=off,best=off+old;
                    for (int j=off+1;j<off+old;j++) if (logits[j]>logits[a]) a=j;
                    for (int j=off+old+1;j<off+classes;j++) if(logits[j]>logits[best]) best=j;
                    double margin=1+logits[best]-logits[a];
                    if (margin>0) {
                        dl[best]+=.2/teacher.length;
                        dl[a]-=.2/teacher.length;
                        loss+=.2*margin/teacher.length;
                    }
                }
            }
        }
        for (int i=0;i<n;i++) for (int j=0;j<classes;j++) b.g[j]+=dl[i*classes+j];
        float[] dpool=new float[pooled.length];
        back(dl,pooled,w,dpool,n,width,classes);
        for (int i=0;i<dpool.length;i++) dpool[i]/=x.length;
        float[][] dy = new float[x.length][];
        Arrays.fill(dy, dpool);
        float[][] dm = high.backward(middle,dy,n,true);
        if (dropout) for (int t=0; t<x.length;t++)
            for (int i=0;i<n*width;i++) dm[t][i]*=mask[t][i];
        low.backward(x,dm,n,false);
        return new Output(logits,loss);
    }

    void step(double rate) {
        double norm = 0;
        int at=0;
        for (Param p : params) for (float g : p.g) {
            gradient[at++] = g;
            norm += g*g;
        }
        if (!Double.isFinite(norm)) throw new ArithmeticException("Nonfinite gradient");
        adam.setLearningRate(rate);
        try (var grad = Nd4j.create(gradient,1,gradient.length)) {
            if (norm>9) grad.muli(3 / Math.sqrt(norm));
            update.applyUpdater(grad,iteration++,0);
            float[] step=grad.data().asFloat();
            at=0;
            for (Param p:params) for (int i=0;i<p.w.length;i++)
                p.w[i]=(float)(p.w[i]*(1-.01*rate)-step[at++]);
        }
    }

    byte[] encode() {
        ByteBuffer data=ByteBuffer.allocate(8+4*gradient.length).order(ByteOrder.LITTLE_ENDIAN);
        data.putInt(width).putInt(classes);
        FloatBuffer all=data.asFloatBuffer();
        for (Param p:params) all.put(p.w);
        return data.array();
    }

    void transfer(byte[] bytes, int fromClasses, boolean keepHead) {
        ByteBuffer data=ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        if(data.getInt()!=width || data.getInt()!=fromClasses
                || data.remaining()!=(gradient.length+(fromClasses-classes)*(width+1))*4)
            throw new IllegalArgumentException("Unexpected source checkpoint");
        FloatBuffer all=data.asFloatBuffer();
        for(int j=0;j<8;j++) all.get(params.get(j).w);
        if(keepHead) {
            if (fromClasses>classes) throw new IllegalArgumentException("Old head too large");
            all.get(w.w,0,fromClasses*width);
            all.get(b.w,0,fromClasses);
        }
    }

    void restore(byte[] bytes) {
        ByteBuffer data=ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        if (data.getInt()!=width || data.getInt()!=classes || data.remaining()!=gradient.length*4)
            throw new IllegalArgumentException("Unexpected GRU dimensions");
        FloatBuffer all=data.asFloatBuffer();
        for (Param p:params) all.get(p.w);
    }
}
