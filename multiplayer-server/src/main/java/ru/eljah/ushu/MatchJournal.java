package ru.eljah.ushu;

import java.io.Closeable;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import ru.eljah.ushu.sim.Snapshot;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.channels.FileLock;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.zip.CRC32;
import static ru.eljah.ushu.OnlineWire.*;

/** A room owns one append-only file. Only the match thread reads and writes.
 * The index stores one offset per four ticks, not every payload in memory. */
final class MatchJournal implements Closeable {
    private static final int HEADER=10,LEASE=11,SAVE=12;
    private final RandomAccessFile file;
    private final CRC32 crc=new CRC32();
    private long[] offsets=new long[1024];
    private int batches;
    private byte[] latest;

    MatchJournal(Path path,Fleet fleet,byte[][] tokens,int[] accepted) throws IOException {
        file=new RandomAccessFile(path.toFile(),"rw");
        try{
            FileLock lock=file.getChannel().tryLock();
            if(lock==null)throw new IOException("Room already in use");
            Writer header=new Writer(HEADER);
            header.number(RULES);header.number(fleet.chart());header.u8(fleet.mode|(fleet.tour==null?0:128));header.u8(fleet.races.length);
            if(file.length()==0)append(header.finish(),true);
            file.seek(0);
            if(!Arrays.equals(read(),header.finish()))throw new IOException("Incompatible room");
            byte[] saved=null;
            while(file.getFilePointer()<file.length()){
                long position=file.getFilePointer();
                byte[] record=read();
                if(record==null){file.setLength(position);break;}
                if(record[0]==VERSION&&record[1]==SAVE){saved=record;continue;}
                Reader r=new Reader(record);
                if(r.type==LEASE){
                    int id=r.u8();tokens[id]=r.bytes(TOKEN);
                }else{
                    check(r.type==STEPS&&r.number()==tick());
                    index(position,record);
                    continue;
                }
                r.end();
            }
            if(saved!=null){
                ByteBuffer buf=ByteBuffer.wrap(saved);
                buf.position(2);
                for(int j=0;j<accepted.length;j++)accepted[j]=buf.getInt();
                Snapshot snapshot=new Snapshot(new String(saved,buf.position(),buf.remaining(),StandardCharsets.US_ASCII));
                fleet.snapshot(snapshot);snapshot.end();
                check(fleet.tick<=tick()&&fleet.tick%BATCH==0);
            }
            while(fleet.tick<tick()){
                Reader r=new Reader(at(fleet.tick));
                check(r.number()==fleet.tick);
                for(int i=0;i<BATCH;i++)replayTick(r,fleet,accepted,true);
                if(r.u8()!=0)restore(r,fleet);
                r.end();
            }
        }catch(IOException|RuntimeException failed){
            file.close();throw failed;
        }
    }
    private byte[] read() throws IOException {
        if(file.length()-file.getFilePointer()<4)return null;
        int n=file.readInt();
        if(n<2||n>2800100)throw new IOException("Invalid journal size");
        if(file.length()-file.getFilePointer()<n+4)return null;
        byte[] data=new byte[n];
        file.readFully(data);
        crc.reset();crc.update(data);
        if(file.readInt()!=(int)crc.getValue())throw new IOException("Journal checksum mismatch");
        return data;
    }
    private long append(byte[] data,boolean sync) throws IOException {
        long pos=file.length();
        file.seek(pos);
        file.writeInt(data.length);file.write(data);
        crc.reset();crc.update(data);file.writeInt((int)crc.getValue());
        if(sync)file.getChannel().force(false);
        return pos;
    }
    static byte[] state(Fleet fleet){
        Snapshot s=new Snapshot();
        fleet.snapshot(s);
        return s.encode().getBytes(StandardCharsets.US_ASCII);
    }
    void checkpoint(Fleet f,int[] accepted) throws IOException {
        byte[] state=state(f);
        ByteBuffer data=ByteBuffer.allocate(2+4*accepted.length+state.length);
        data.put((byte)VERSION).put((byte)SAVE);
        for(int seq:accepted)data.putInt(seq);
        append(data.put(state).array(),true);
    }
    void lease(int id,byte[] token) throws IOException {
        Writer w=new Writer(LEASE);
        w.u8(id);w.bytes(token);append(w.finish(),true);
    }
    private void index(long pos,byte[] frame){
        if(batches==offsets.length)offsets=Arrays.copyOf(offsets,2*offsets.length);
        offsets[batches++]=pos;
        latest=frame;
    }
    void commit(byte[] frame) throws IOException {
        index(append(frame,true),frame);
    }
    int tick(){return batches*BATCH;}
    byte[] at(int tick) throws IOException {
        int batch=tick/BATCH;
        if(batch==batches-1)return latest;
        file.seek(offsets[batch]);
        return read();
    }
    public void close() throws IOException {file.close();}
}
