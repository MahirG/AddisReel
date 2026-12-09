package et.addisreel.studio;

import org.junit.Test;
import static org.junit.Assert.*;

public class HyperCompressPolicyTest {
    @Test public void smallAndAlreadyEfficientFilesStayOriginal(){
        assertEquals(0,HyperCompressPolicy.targetVideoBitrate(12*HyperCompressPolicy.MIB,60000,1080,1920,30,192000));
        assertEquals(0,HyperCompressPolicy.targetVideoBitrate(60*HyperCompressPolicy.MIB,120000,1080,1920,30,192000));
    }
    @Test public void oversizedVideoGetsConservativeTarget(){
        int target=HyperCompressPolicy.targetVideoBitrate(300*HyperCompressPolicy.MIB,60000,1080,1920,30,192000);
        assertTrue(target>=1080*1920*30*0.12);
        assertTrue(target<300*HyperCompressPolicy.MIB*8.0/60*0.82);
    }
    @Test public void outputMustActuallySaveSpaceAndFitUploadLimit(){
        assertTrue(HyperCompressPolicy.acceptSize(1000,700,900));
        assertFalse(HyperCompressPolicy.acceptSize(1000,900,1000));
        assertFalse(HyperCompressPolicy.acceptSize(1000,700,600));
        assertFalse(HyperCompressPolicy.acceptSize(1000,0,1000));
    }
    @Test public void durationGuardRejectsTruncation(){
        assertTrue(HyperCompressPolicy.acceptDuration(90000,89800));
        assertFalse(HyperCompressPolicy.acceptDuration(90000,87000));
    }
    @Test public void missingMetadataNeverTriggersCompression(){
        assertEquals(0,HyperCompressPolicy.targetVideoBitrate(300*HyperCompressPolicy.MIB,0,1080,1920,30,192000));
        assertEquals(0,HyperCompressPolicy.targetVideoBitrate(300*HyperCompressPolicy.MIB,60000,1080,1920,0,192000));
    }
}
