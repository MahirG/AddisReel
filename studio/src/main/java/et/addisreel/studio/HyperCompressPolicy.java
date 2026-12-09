package et.addisreel.studio;

/** Conservative sizing policy; does not claim perceptually lossless output. */
final class HyperCompressPolicy {
    static final long MIB=1024L*1024L;
    static final long MIN_BYTES=50*MIB;
    static final long MAX_INPUT=2L*1024*MIB;
    private HyperCompressPolicy(){}
    static int targetVideoBitrate(long bytes,long durationMs,int width,int height,double fps,int audioBitrate) {
        if(bytes<MIN_BYTES||bytes>MAX_INPUT||durationMs<1000||width<2||height<2||
                width>4096||height>4096||!Double.isFinite(fps)||fps<1||fps>60)return 0;
        double sourceVideo=bytes*8000.0/durationMs-Math.max(0,audioBitrate);
        // Keep a generous pixel-rate floor and make only meaningful reductions.
        double floor=Math.max(800_000.0,width*(double)height*fps*0.12);
        double target=Math.max(floor,sourceVideo*0.72);
        if(target>sourceVideo*0.82||target>Integer.MAX_VALUE)return 0;
        return (int)Math.ceil(target);
    }
    static boolean acceptSize(long original,long candidate,long limit){
        return candidate>0&&candidate<=limit&&candidate<=original*0.85;
    }
    static boolean acceptDuration(long originalMs,long resultMs){
        return originalMs>0&&resultMs>0&&Math.abs(resultMs-originalMs)<=Math.max(200,Math.min(1000,originalMs/100));
    }
}
