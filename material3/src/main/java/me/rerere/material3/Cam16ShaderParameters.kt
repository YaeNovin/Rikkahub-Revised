package me.rerere.material3

import hct.ViewingConditions

/** Keep shader CAM16 aligned with the pinned MCU implementation, rather than
 * duplicating undocumented numeric viewing-condition constants in the app. */
data class Cam16ShaderParameters(val rgbD: FloatArray, val fl: Float, val aw: Float,
    val nbb: Float, val ncb: Float, val nc: Float, val n: Float, val c: Float, val z: Float)

fun defaultCam16ShaderParameters(): Cam16ShaderParameters = ViewingConditions.DEFAULT.run {
    Cam16ShaderParameters(rgbD.map { it.toFloat() }.toFloatArray(), fl.toFloat(), aw.toFloat(),
        nbb.toFloat(), ncb.toFloat(), nc.toFloat(), n.toFloat(), c.toFloat(), z.toFloat())
}
