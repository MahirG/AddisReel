package et.addisreel.app

import org.junit.Assert.*
import org.junit.Test

class EpisodeTransitionPolicyTest {
 @Test fun currentEpisodeAlwaysHasPriority(){
    assertTrue(EpisodeTransitionPolicy.shouldResolve(true,true,true,20_000,4_000,true))
    assertFalse(EpisodeTransitionPolicy.shouldResolve(true,true,true,20_000,500,true))
    assertFalse(EpisodeTransitionPolicy.shouldResolve(false,true,true,20_000,20_000,true))
    assertFalse(EpisodeTransitionPolicy.shouldResolve(true,true,false,20_000,20_000,true))
    assertFalse(EpisodeTransitionPolicy.shouldResolve(true,true,true,50_000,50_000,true))
 }
 @Test fun meteredNetworksWarmOnlyManifest(){
    assertTrue(EpisodeTransitionPolicy.shouldWarm(true,true,true,15_000,12_000,true,true,true))
    assertFalse(EpisodeTransitionPolicy.shouldWarm(true,true,true,15_000,12_000,true,true,false))
    assertFalse(EpisodeTransitionPolicy.shouldWarm(true,true,true,15_000,2_000,true,false,true))
 }
 @Test fun staleWrongOrRejectedCredentialsAreNotReused(){
    assertTrue(EpisodeTransitionPolicy.reusableLink("show",2,"show",2,30_000,10_000,false))
    assertFalse(EpisodeTransitionPolicy.reusableLink("show",2,"other",2,30_000,10_000,false))
    assertFalse(EpisodeTransitionPolicy.reusableLink("show",2,"show",2,60_000,10_000,false))
    assertFalse(EpisodeTransitionPolicy.reusableLink("show",2,"show",2,30_000,10_000,true))
 }
 @Test fun posterHandoffStopsAfterRealFrameOrTerminalState(){
    assertTrue(EpisodeTransitionPolicy.shouldHoldPoster(false,false,false))
    assertFalse(EpisodeTransitionPolicy.shouldHoldPoster(true,false,false))
    assertFalse(EpisodeTransitionPolicy.shouldHoldPoster(false,false,true))
 }
 @Test fun childManifestCannotEscapeMediaPrefix(){
    assertTrue(EpisodeTransitionPolicy.validChildManifest("360p/index.m3u8"))
    assertFalse(EpisodeTransitionPolicy.validChildManifest("../master.m3u8"))
    assertFalse(EpisodeTransitionPolicy.validChildManifest("https://evil.test/index.m3u8"))
    assertFalse(EpisodeTransitionPolicy.validChildManifest("360p/segment.ts"))
 }
}
