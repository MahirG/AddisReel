package et.addisreel.app

import org.junit.Assert.*
import org.junit.Test

class PrestigePolicyTest {
    @Test fun sharingNeverExceedsThirtyFivePercentOfAvailableHeight(){
        listOf(0f,100f,220f,480f,760f,900f).forEach{height->
            assertEquals(height*.35f,cinemaShareSheetHeight(height),.001f)
        }
        assertEquals(0f,cinemaShareSheetHeight(-20f),0f)
    }
    @Test fun tallPortraitUsesIndependentRail(){
        val g=PrestigePolicy.geometry(360f,760f,1f,true)
        assertFalse(g.compact);assertFalse(g.wideShort);assertEquals(64f,g.footerBottom,0f);assertEquals(.30f,g.subtitleInset,0f)
    }
    @Test fun smallAndLargeTextScreensUseCompactLayout(){
        assertTrue(PrestigePolicy.geometry(320f,480f,1f,true).compact)
        assertTrue(PrestigePolicy.geometry(360f,760f,1.5f,true).compact)
        val g=PrestigePolicy.geometry(640f,300f,1f,true)
        assertTrue(g.wideShort);assertTrue(g.compact);assertEquals(62f,g.footerBottom,0f)
        assertTrue(g.controlBottom<300f)
        assertFalse(PrestigePolicy.geometry(380f,220f,1f,true).wideShort)
    }
    @Test fun iconRailUsesConsistentSpacingAndFooterAnchor(){
        val g=PrestigePolicy.geometry(393f,830f,1f,true)
        assertFalse(g.compact)
        assertEquals(56f,PrestigePolicy.railWidth,0f)
        assertTrue(PrestigePolicy.railActionHeight>=48f)
        assertEquals(4f,PrestigePolicy.railGap,0f)
        assertEquals(g.footerBottom+48f,PrestigePolicy.railBottom(g.footerBottom),0f)
        assertTrue(PrestigePolicy.railBottom(g.footerBottom)+4*PrestigePolicy.railActionHeight+3*PrestigePolicy.railGap<830f)
    }
    @Test fun watermarkChangesToDistinctSafePairEveryThirtySeconds(){
        assertEquals(30000L,PrestigePolicy.WATERMARK_INTERVAL_MS)
        assertEquals(6,PrestigePolicy.watermarkPairs(true,true).size)
        val current=0 to 3
        for(i in -20..20){
            val next=PrestigePolicy.nextWatermarkPair(current,true,true,i)
            assertNotEquals(current,next)
            assertNotEquals(next.first%2,next.second%2)
            assertTrue(next in PrestigePolicy.watermarkPairs(true,true))
        }
        assertEquals(1 to 2,PrestigePolicy.nextWatermarkPair(current,true,false,0))
    }
    @Test fun rightWatermarkClearsReactionRail(){
        assertEquals(360f,PrestigePolicy.watermarkBottomInset(118f,360f,true),0f)
        assertEquals(118f,PrestigePolicy.watermarkBottomInset(118f,360f,false),0f)
        assertTrue(PrestigePolicy.watermarkPlacement(800f,56f,360f).showLower)
        assertFalse(PrestigePolicy.watermarkPlacement(420f,56f,360f).showLower)
    }
    @Test fun watermarkStaysOutsideHeaderAndFooterAndAvoidsTinyLayouts(){
        val normal=PrestigePolicy.watermarkPlacement(800f,56f,118f)
        assertEquals(.18f,PrestigePolicy.watermarkOpacity,0f)
        assertEquals(.26f,PrestigePolicy.watermarkShadowOpacity,0f)
        assertEquals(64f,normal.top,0f)
        assertEquals(126f,normal.bottom,0f)
        assertTrue(normal.showLower)
        assertFalse(PrestigePolicy.watermarkPlacement(180f,56f,118f).showLower)
        val tallFooter=PrestigePolicy.watermarkPlacement(800f,80f,180f)
        assertEquals(88f,tallFooter.top,0f)
        assertEquals(188f,tallFooter.bottom,0f)
        assertTrue(tallFooter.showLower)
    }
    @Test fun measuredDockKeepsVolumeAboveRealRail(){
        assertEquals(420f,PrestigePolicy.measuredVolumeBottom(800f,380f),0f)
        assertEquals(0f,PrestigePolicy.measuredVolumeBottom(200f,250f),0f)
        assertEquals(800f,PrestigePolicy.measuredVolumeBottom(800f,-10f),0f)
        val bottom=PrestigePolicy.measuredVolumeBottom(800f,380f)
        assertEquals(PrestigePolicy.Adjustment.VOLUME,PrestigePolicy.adjustment(0f,-40f,390f,419f,400f,800f,bottom))
        assertEquals(PrestigePolicy.Adjustment.EPISODE,PrestigePolicy.adjustment(0f,-40f,390f,421f,400f,800f,bottom))
    }
    @Test fun dockLabelsIncludeEpisodeTotalAndLongDurations(){
        assertEquals("Episode 01/10 · Comedy",PrestigePolicy.episodeMetadata(1,10,"Comedy"))
        assertEquals("Episode 02/2",PrestigePolicy.episodeMetadata(2,2,""))
        assertEquals("00:00",PrestigePolicy.timeLabel(-1))
        assertEquals("05:09",PrestigePolicy.timeLabel(309000))
        assertEquals("01:02:03",PrestigePolicy.timeLabel(3723000))
    }
    @Test fun fifthActionExtendsRailDownwardWithoutChangingVolumeBoundary(){
        val footer=64f
        assertEquals(52f,PrestigePolicy.extendedRailBottom(footer),0f)
        val previous=PrestigePolicy.railBottom(footer)+4*PrestigePolicy.railActionHeight+3*PrestigePolicy.railGap
        val extended=PrestigePolicy.extendedRailBottom(footer)+5*PrestigePolicy.railActionHeight+4*PrestigePolicy.railGap
        assertEquals(previous,extended,0f)
        assertEquals(800f-extended,PrestigePolicy.volumeBottom(800f,false,footer),0f)
    }
    @Test fun pureCinemaRestoresSubtitleSpace(){
        val g=PrestigePolicy.geometry(360f,760f,1f,false)
        assertEquals(.08f,g.subtitleInset,0f);assertEquals(0f,g.controlBottom,0f)
    }
    @Test fun autoplayNeverInterruptsAnOverlayOrBackground(){
        assertTrue(PrestigePolicy.shouldAutoAdvance(true,true,true,false,false,false,true))
        assertFalse(PrestigePolicy.shouldAutoAdvance(true,true,true,false,true,false,true))
        assertFalse(PrestigePolicy.shouldAutoAdvance(true,true,true,false,false,true,true))
        assertFalse(PrestigePolicy.shouldAutoAdvance(true,true,true,false,false,false,false))
        assertFalse(PrestigePolicy.shouldAutoAdvance(true,true,true,true,false,false,true))
        assertFalse(PrestigePolicy.shouldAutoAdvance(true,false,true,false,false,false,true))
    }
    @Test fun singleTapPlaybackRequiresAvailablePlayerAndNoOverlay(){
        assertTrue(PrestigePolicy.canTogglePlayback(false,false,false,false,true))
        assertFalse(PrestigePolicy.canTogglePlayback(true,false,false,false,true))
        assertFalse(PrestigePolicy.canTogglePlayback(false,true,false,false,true))
        assertFalse(PrestigePolicy.canTogglePlayback(false,false,true,false,true))
        assertFalse(PrestigePolicy.canTogglePlayback(false,false,false,true,true))
        assertFalse(PrestigePolicy.canTogglePlayback(false,false,false,false,false))
    }
    @Test fun doubleTapAddsOnlyOneLikeAndNeverInterruptsPlayback(){
        assertTrue(PrestigePolicy.acceptDoubleTap(false,false,false,false,true,false,false))
        assertFalse(PrestigePolicy.acceptDoubleTap(false,false,false,false,true,true,false))
        assertFalse(PrestigePolicy.acceptDoubleTap(false,false,false,false,true,false,true))
        assertFalse(PrestigePolicy.acceptDoubleTap(true,false,false,false,true,false,false))
        assertFalse(PrestigePolicy.acceptDoubleTap(false,true,false,false,true,false,false))
        assertFalse(PrestigePolicy.acceptDoubleTap(false,false,true,false,true,false,false))
        assertFalse(PrestigePolicy.acceptDoubleTap(false,false,false,true,true,false,false))
        assertFalse(PrestigePolicy.acceptDoubleTap(false,false,false,false,false,false,false))
    }
    @Test fun gesturesRespectStartingZoneAndDominantDirection(){
        val w=400f;val h=800f;val bottom=PrestigePolicy.volumeBottom(h,false,64f)
        assertEquals(452f,bottom,0f)
        fun gesture(dx:Float,dy:Float,x:Float,y:Float)=PrestigePolicy.adjustment(dx,dy,x,y,w,h,bottom)
        assertEquals(PrestigePolicy.Adjustment.BRIGHTNESS,gesture(40f,4f,20f,50f))
        assertEquals(PrestigePolicy.Adjustment.BRIGHTNESS,gesture(-40f,4f,390f,200f))
        assertEquals(PrestigePolicy.Adjustment.NONE,gesture(40f,4f,20f,201f))
        for(y in listOf(201f,300f,599f,790f))for(x in listOf(10f,200f,390f)){
            assertEquals(PrestigePolicy.Adjustment.NONE,gesture(40f,0f,x,y))
            assertEquals(PrestigePolicy.Adjustment.NONE,gesture(-40f,0f,x,y))
        }
        for(y in listOf(0f,50f,199f,200f))for(x in listOf(10f,200f,390f)){
            assertEquals(PrestigePolicy.Adjustment.BRIGHTNESS,gesture(40f,0f,x,y))
            assertEquals(PrestigePolicy.Adjustment.BRIGHTNESS,gesture(-40f,0f,x,y))
        }
        assertEquals(PrestigePolicy.Adjustment.VOLUME,gesture(3f,-40f,390f,20f))
        assertEquals(PrestigePolicy.Adjustment.VOLUME,gesture(3f,40f,300f,bottom))
        assertEquals(PrestigePolicy.Adjustment.EPISODE,gesture(3f,-40f,150f,100f))
        assertEquals(PrestigePolicy.Adjustment.EPISODE,gesture(3f,40f,390f,bottom+1))
        assertEquals(682f,PrestigePolicy.volumeBottom(h,true,126f),0f)
    }
    @Test fun episodeSwipesRespectThresholdAndSeriesLimits(){
        assertEquals(1,PrestigePolicy.episodeStep(-120f,110f,1,3))
        assertEquals(-1,PrestigePolicy.episodeStep(120f,110f,2,3))
        assertEquals(0,PrestigePolicy.episodeStep(-120f,110f,3,3))
        assertEquals(0,PrestigePolicy.episodeStep(120f,110f,1,3))
        assertEquals(0,PrestigePolicy.episodeStep(50f,110f,2,3))
    }
    @Test fun swipeLevelsStayWithinValidLimits(){
        assertEquals(.7f,PrestigePolicy.adjustedLevel(.5f,20f,100f),.001f)
        assertEquals(.3f,PrestigePolicy.adjustedLevel(.5f,-20f,100f),.001f)
        assertEquals(0f,PrestigePolicy.adjustedLevel(.5f,-200f,100f),0f)
        assertEquals(1f,PrestigePolicy.adjustedLevel(.5f,200f,100f),0f)
        assertEquals(.03f,PrestigePolicy.adjustedLevel(.5f,-200f,100f,.03f),0f)
    }
    @Test fun finaleRecommendsOnlyAnotherPublishedStoryAndHonorsPrivacy(){
        val items=listOf(
            PrestigePolicy.FinaleCandidate("current","Drama",false),
            PrestigePolicy.FinaleCandidate("first","Comedy",false),
            PrestigePolicy.FinaleCandidate("done","Drama",true),
            PrestigePolicy.FinaleCandidate("next","Drama",false),
            PrestigePolicy.FinaleCandidate("","Drama",false)
        )
        assertEquals("next",PrestigePolicy.finaleRecommendation("current","Drama",items,true))
        assertEquals("first",PrestigePolicy.finaleRecommendation("current","Drama",items,false))
        assertEquals("first",PrestigePolicy.finaleRecommendation("current","Drama",items.filter{it.id!="next"},true))
        assertNull(PrestigePolicy.finaleRecommendation("current","Drama",items.filter{it.id=="current"||it.id.isBlank()},true))
        assertNull(PrestigePolicy.finaleRecommendation("current","Drama",emptyList(),false))
    }
    @Test fun heartBurstRespectsMotionAndSelection(){
        assertTrue(PrestigePolicy.shouldBurst(false,false,false,false))
        assertFalse(PrestigePolicy.shouldBurst(true,false,false,false))
        assertFalse(PrestigePolicy.shouldBurst(false,true,false,false))
        assertFalse(PrestigePolicy.shouldBurst(false,false,true,false))
        assertFalse(PrestigePolicy.shouldBurst(false,false,false,true))
    }
}
