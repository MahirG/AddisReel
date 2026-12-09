package et.addisreel.app

import org.junit.Assert.*
import org.junit.Test

class UpdateTransferTest {
    @Test fun reportsActualTransferAndUnknownLength(){
        assertEquals(50,UpdateTransfer(5L*1024*1024,10L*1024*1024).percent)
        assertNull(UpdateTransfer(1024,null).percent)
        assertNull(UpdateTransfer(1024,0).percent)
    }
    @Test fun capsBeforeVerificationAndClamps(){
        assertEquals(99,UpdateTransfer(100,100).percent)
        assertEquals(100,UpdateTransfer(100,100,true).percent)
        assertEquals(0,UpdateTransfer(-10,100).percent)
    }
}
