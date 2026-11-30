package com.example.zitounaproject.ai
import org.junit.Assert.*
import org.junit.Test
class DetectionSummaryTest {
 @Test fun noDetectionsNeverProduceAPurityScore() {
  val summary=DetectionSummary.from(emptyList())
  assertEquals(0,summary.total);assertNull(summary.healthyPercent);assertNull(summary.defectivePercent)
 }
 @Test fun ratiosUseCountsIncludingExplicitlyFlaggedUncertainProposals() {
  val boxes=listOf(Detection(0,.8f,0f,0f,10f,10f,.5f),Detection(1,.2f,20f,0f,30f,10f,.1f,true),Detection(1,.9f,40f,0f,50f,10f,.8f))
  val summary=DetectionSummary.from(boxes)
  assertEquals(3,summary.total);assertEquals(1,summary.uncertain)
  assertEquals(100.0/3,summary.healthyPercent!!,1e-8)
  assertEquals(200.0/3,summary.defectivePercent!!,1e-8)
 }
}
