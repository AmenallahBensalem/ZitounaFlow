package com.example.zitounaproject.ai
import org.junit.Test
import org.junit.Assert.*
class DetectionCoreTest {
 @Test fun thresholdsAreAppliedPerClass() {
  val raw=FloatArray(50400)
  for(i in 0..1) { raw[i]=.5f;raw[8400+i]=.5f;raw[2*8400+i]=.2f;raw[3*8400+i]=.2f }
  raw[4*8400]=.10f;raw[5*8400+1]=.20f
  val detections=DetectionCore.decode(raw,Letterbox.of(640,640),confidenceByClass=floatArrayOf(.05f,.25f))
  assertEquals(1,detections.size);assertEquals(0,detections[0].cls)
 }
 @Test(expected=IllegalArgumentException::class) fun invalidThresholdContractIsRejected() {
  DetectionCore.decode(FloatArray(50400),Letterbox.of(640,640),confidenceByClass=floatArrayOf(.05f,Float.NaN))
 }
 @Test fun inverseLetterboxAndClassAwareNms() {
  val raw=FloatArray(6*8400)
  for(i in 0..2) {raw[i]=.5f;raw[8400+i]=.5f;raw[2*8400+i]=.5f;raw[3*8400+i]=.25f}
  raw[4*8400]=.8f;raw[4*8400+1]=.7f;raw[5*8400+2]=.9f
  val boxes=DetectionCore.decode(raw,Letterbox.of(1280,640))
  assertEquals(2,boxes.size);assertEquals(1,boxes[0].cls)
  assertEquals(320f,boxes[0].left,.001f);assertEquals(160f,boxes[0].top,.001f)
  val display=DetectionCore.forDisplay(boxes);assertEquals(1,display.size);assertTrue(display[0].uncertain)
 }
 @Test fun noDetectionIsNotAHealthyClass() {
  assertTrue(DetectionCore.decode(FloatArray(50400),Letterbox.of(640,640)).isEmpty())
 }
 @Test fun ignoresInvalidCoordinates() {
  val raw=FloatArray(50400);raw[4*8400]=.99f;raw[0]=Float.NaN
  assertTrue(DetectionCore.decode(raw,Letterbox.of(640,640)).isEmpty())
 }
 @Test fun paddingIsCenteredForOddDimensions() {
  val lb=Letterbox.of(731,400);assertEquals(640,lb.resizedWidth);assertEquals((640-lb.resizedHeight)/2,lb.padY)
 }
 @Test fun decodes960OutputAndReversesPadding() {
  val n=18900;val raw=FloatArray(6*n)
  raw[0]=.5f;raw[n]=.5f;raw[2*n]=.2f;raw[3*n]=.2f;raw[5*n]=.8f
  val boxes=DetectionCore.decode(raw,Letterbox.of(1920,960,960))
  assertEquals(1,boxes.size);assertEquals(1,boxes[0].cls)
  assertEquals(768f,boxes[0].left,.01f);assertEquals(288f,boxes[0].top,.01f)
  assertEquals(1152f,boxes[0].right,.01f);assertEquals(672f,boxes[0].bottom,.01f)
 }
}
