package com.example.zitounaproject.ai

import kotlin.math.*

data class Detection(val cls: Int, val score: Float, val left: Float, val top: Float,
    val right: Float, val bottom: Float, val margin: Float, val uncertain: Boolean = false)
data class Letterbox(val width: Int, val height: Int, val resizedWidth: Int, val resizedHeight: Int,
    val padX: Int, val padY: Int, val size: Int = 640) {
    companion object {
        fun of(w: Int, h: Int, size: Int = 640): Letterbox {
            require(w > 0 && h > 0)
            val scale = min(size.toDouble()/w, size.toDouble()/h)
            val rw = floor(w*scale+0.5).toInt(); val rh = floor(h*scale+0.5).toInt()
            return Letterbox(w,h,rw,rh,(size-rw)/2,(size-rh)/2,size)
        }
    }
}
object DetectionCore {
    fun iou(a: Detection,b: Detection): Float {
        val intersection=max(0f,min(a.right,b.right)-max(a.left,b.left))*max(0f,min(a.bottom,b.bottom)-max(a.top,b.top))
        val union=(a.right-a.left)*(a.bottom-a.top)+(b.right-b.left)*(b.bottom-b.top)-intersection
        return if(union>0f) intersection/union else 0f
    }
    /** Raw LiteRT output: [1,6,anchors], normalized cx,cy,w,h,p(saine),p(defectueuse).
     * No objectness channel and no extra sigmoid. Class-aware NMS matches predict(). */
    fun decode(raw: FloatArray, lb: Letterbox, confidence: Float=.25f, nmsIou: Float=.7f,
        confidenceByClass: FloatArray=floatArrayOf(confidence,confidence)): List<Detection> {
        val anchors=(lb.size/8)*(lb.size/8)+(lb.size/16)*(lb.size/16)+(lb.size/32)*(lb.size/32)
        require(raw.size==6*anchors)
        require(confidenceByClass.size==2 && confidenceByClass.all { it.isFinite() && it in 0f..1f })
        val candidates=ArrayList<Detection>()
        for(i in 0 until anchors) {
            val a=raw[4*anchors+i];val b=raw[5*anchors+i];val score=max(a,b)
            val cls=if(b>a) 1 else 0
            if(!score.isFinite() || score<confidenceByClass[cls]) continue
            val x=raw[i]*lb.size;val y=raw[anchors+i]*lb.size
            val w=raw[2*anchors+i]*lb.size;val h=raw[3*anchors+i]*lb.size
            if(!x.isFinite()||!y.isFinite()||!w.isFinite()||!h.isFinite()||w<=0||h<=0) continue
            // NMS in input coordinates, before clipping to the original frame.
            candidates.add(Detection(cls,score,x-w/2,y-h/2,x+w/2,y+h/2,abs(a-b)))
        }
        val kept=ArrayList<Detection>()
        for(d in candidates.sortedByDescending { it.score }) {
            if(kept.none { it.cls==d.cls && iou(it,d)>nmsIou }) kept.add(d)
            if(kept.size==300) break
        }
        val gain=min(lb.size.toFloat()/lb.width,lb.size.toFloat()/lb.height)
        return kept.map { d -> d.copy(
            left=((d.left-lb.padX)/gain).coerceIn(0f,lb.width.toFloat()),
            right=((d.right-lb.padX)/gain).coerceIn(0f,lb.width.toFloat()),
            top=((d.top-lb.padY)/gain).coerceIn(0f,lb.height.toFloat()),
            bottom=((d.bottom-lb.padY)/gain).coerceIn(0f,lb.height.toFloat()))
        }.filter { it.right>it.left && it.bottom>it.top }
    }
    /** UI policy, not a calibrated third learned class. Merge conflicting overlaps. */
    fun forDisplay(raw: List<Detection>): List<Detection> {
        val kept=ArrayList<Detection>()
        for(d in raw.sortedByDescending { it.score }) {
            val overlap=kept.indexOfFirst { it.cls!=d.cls && iou(it,d)>.7f }
            if(overlap>=0) kept[overlap]=kept[overlap].copy(uncertain=true)
            else kept.add(d.copy(uncertain=d.score<.5f || d.margin<.15f))
        }
        return kept
    }
}
