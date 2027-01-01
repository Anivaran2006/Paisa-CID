package com.paisacid.app.core.design

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics

enum class Mood { CURIOUS, HAPPY, SAD }

// Original ink drawing. The hat, lapels, face and glass share a 200-unit artboard.
private val skin = Color(0xFFFFBB9C)
private val shade = Color(0xFFD57A7B)
private val coat = Color(0xFF42548F)
private val hat = Color(0xFF2A345F)
private val sketch = java.util.concurrent.ConcurrentHashMap<String, Path>()

private fun DrawScope.pen(d: String, fill: Color? = null, width: Float = 3.2f, line: Color = Ink) {
    val path = sketch.getOrPut(d) { PathParser().parsePathString(d).toPath() }
    fill?.let { drawPath(path, it) }
    if (width > 0f) drawPath(path, line, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

@Composable
fun Detective(modifier: Modifier = Modifier, mood: Mood = Mood.CURIOUS) {
    Canvas(modifier.aspectRatio(1f).semantics {
        contentDescription = when (mood) {
            Mood.SAD -> "Detective shedding a tear"
            Mood.HAPPY -> "Delighted detective"
            Mood.CURIOUS -> "Detective inspecting a rupee coin"
        }
    }) {
        scale(size.minDimension / 200f, pivot = Offset.Zero) {
            drawCircle(Color(0xFF718EFF), 79f, Offset(100f, 102f))
            pen("M18 84L6 76 M23 74L15 62 M161 41L173 29 M169 51L188 45", width = 4f, line = Periwinkle)
            pen("M25 174Q35 132 69 133L125 133Q158 135 174 177Q113 207 25 174Z", coat)
            pen("M73 119L115 119L131 143L93 189L62 146Z", Frost)
            pen("M95 147L107 155L102 165L110 186L89 187L94 165L86 155Z", Coral, 2.8f)
            pen("M94 146L72 162L61 132L124 128L119 162Z", Frost, 2.7f)
            pen("M89 188L53 163L63 154L41 148L53 125L70 122Z M107 187L138 162L127 155L149 143L129 120L119 124Z", Color(0xFF728DDB))
            pen("M51 152L60 147 M53 156L61 151 M58 164L66 157 M63 166L69 161 M68 169L73 164 M75 174L78 170", width = 1.4f)
            pen("M50 97Q30 68 49 46Q75 18 126 51Q161 70 138 109L65 121Z", Ink)
            pen("M55 86Q44 71 37 87Q32 106 53 111C63 140 80 149 102 144Q141 139 139 93L132 60L59 65Z", skin)
            pen("M58 81L133 64L136 78Q102 73 58 98Z M57 105Q66 133 90 142Q66 137 57 105Z", shade, 0f)
            pen("M42 94Q46 87 51 97 M46 100L50 101", width = 2.2f)
            pen("M56 82L55 101Q65 96 66 78Z", Ink)
            pen("M71 85Q81 76 90 83 M110 81Q120 74 128 79", width = 5.4f)
            if (mood == Mood.HAPPY) {
                pen("M74 99Q82 85 90 98 M111 97Q120 85 127 95", width = 4f)
                pen("M84 121Q101 149 119 119Z", Frost)
            } else {
                drawOval(Ink, Offset(79f, 90f), androidx.compose.ui.geometry.Size(8f, 13f))
                drawOval(Ink, Offset(115f, 87f), androidx.compose.ui.geometry.Size(8f, 13f))
                drawCircle(Frost, 1.7f, Offset(84f, 93f))
                drawCircle(Frost, 1.7f, Offset(120f, 90f))
                if (mood == Mood.SAD) {
                    pen("M82 101Q65 127 77 128Q90 127 82 101Z M123 101Q119 126 131 123Q139 118 123 101Z", Color(0xFF93D7E6), 2f)
                    pen("M93 134Q101 126 110 133", width = 3.2f)
                } else pen("M93 131Q99 134 107 129", width = 2.7f)
            }
            pen("M101 111C84 102 82 124 66 112C71 132 91 130 101 119C112 131 131 126 134 108C121 122 114 102 101 111Z", Ink, 2f)
            pen("M99 92Q101 99 109 103Q115 110 98 111", skin, 2.6f)
            pen("M66 125L72 130 M70 124L75 129 M74 125L78 129 M112 136L115 132 M117 134L120 129", width = 1.35f)
            // Slouched felt fedora and ribbon
            pen("M37 69C42 45 38 29 57 22C67 18 74 23 84 19C120 3 125 30 139 54L143 66L42 79Z", hat)
            pen("M52 52C53 31 55 28 75 30Q64 30 64 50Z M91 24Q112 15 120 41Q106 26 91 24", coat, 0f)
            pen("M61 31Q80 32 92 26 M111 32L116 41 M106 35L110 42 M102 38L104 43", width = 2f)
            pen("M39 58Q85 43 136 49L142 63L37 75Z", Color(0xFF9ACAFD))
            pen("M20 82Q15 69 73 61C125 54 159 55 167 65Q172 72 139 71Q94 71 52 82Q24 90 20 82Z", Color(0xFF5D75BB))
            pen("M30 79Q72 63 147 66 M51 62L53 69 M56 61L58 67 M61 60L63 65", width = 1.6f)
            // Magnifier, fist, sleeve
            pen("M146 131L155 126L184 166Q184 175 173 175Z", Cobalt)
            drawCircle(Frost, 30f, Offset(149f, 107f))
            drawCircle(Ink, 30f, Offset(149f, 107f), style = Stroke(4f))
            coin(Offset(149f, 107f), 24f)
            pen("M134 102Q135 95 144 92", width = 4f, line = Frost)
            pen("M136 180L143 155L169 157L174 177L162 184Z", coat)
            pen("M143 158L140 149Q138 143 147 140L156 136Q167 133 169 141L177 154Q176 163 166 165L155 166Z", skin)
            pen("M149 146L157 142 M153 152L162 147 M158 158L166 153", width = 2.6f)
        }
    }
}

fun DrawScope.coin(center: Offset, radius: Float) {
    translate(center.x - radius, center.y - radius) {
        scale(radius / 24f, pivot = Offset.Zero) {
            drawCircle(Color(0xFF98E7FF), 24f, Offset(24f, 24f))
            drawCircle(Ink, 24f, Offset(24f, 24f), style = Stroke(2.5f))
            drawCircle(hat, 19f, Offset(24f, 24f), style = Stroke(1.3f))
            pen("M16 13H33 M16 19H32 M19 13Q27 13 27 20Q26 26 17 26L29 37", width = 3.8f)
        }
    }
}

@Composable
fun PaperClip(modifier: Modifier = Modifier) {
    val color = androidx.compose.material3.MaterialTheme.colorScheme.onSurface
    Canvas(modifier.aspectRatio(.5f)) {
        scale(size.width / 20f, pivot = Offset.Zero) {
            pen("M14 10L14 28C14 40 2 40 2 31L2 9C2 -1 18 -1 18 9L18 32C18 44 6 42 6 33L6 11", width = 2f, line = color)
        }
    }
}
