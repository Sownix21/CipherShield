package com.example

import android.graphics.Bitmap
import android.graphics.HardwareRenderer
import android.graphics.PixelFormat
import android.graphics.RenderNode
import android.media.ImageReader
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.ui.theme.MyApplicationTheme
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [30, 33], qualifiers = "w400dp-h900dp-mdpi")
class GlassTest {
    private fun frame(root: View, name: String): Bitmap {
        val width = 400
        val height = 900
        fun refresh(view: View) {
            view.invalidate()
            if (view is android.view.ViewGroup) {
                for (i in 0 until view.childCount) refresh(view.getChildAt(i))
            }
        }
        repeat(5) {
            androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
            refresh(root)
            root.requestLayout()
            root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
            root.layout(0, 0, width, height)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(80))
        }
        val node = RenderNode("test scene")
        node.setPosition(0, 0, width, height)
        val renderer = HardwareRenderer()
        val image = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2).use { reader ->
            try {
                renderer.setSurface(reader.surface)
                renderer.setContentRoot(node)
                repeat(2) {
                    refresh(root)
                    val canvas = node.beginRecording()
                    try { root.draw(canvas) } finally { node.endRecording() }
                    renderer.createRenderRequest().setWaitForPresent(true).syncAndDraw()
                    requireNotNull(reader.acquireNextImage()).use { output ->
                        val plane = output.planes.single()
                        val buffer = plane.buffer
                        val packed = java.nio.ByteBuffer.allocateDirect(width * height * 4)
                        require(plane.pixelStride == 4)
                        for (y in 0 until height) {
                            val row = buffer.duplicate()
                            row.position(y * plane.rowStride)
                            row.limit(row.position() + width * 4)
                            packed.put(row)
                        }
                        packed.flip()
                        image.copyPixelsFromBuffer(packed)
                    }
                    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(32))
                }
            } finally {
                renderer.destroy()
                node.discardDisplayList()
            }
        }
        val file = File("build/reports/glass/api" + android.os.Build.VERSION.SDK_INT + "-" + name + ".png")
        file.parentFile!!.mkdirs()
        file.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return image
    }

    @Test fun recordedBackdropTracksTheSceneAndRespectsSolidMode() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        try {
            controller.windowFocusChanged(true)
            val activity = controller.get()
            var solid by mutableStateOf(false)
            var swapped by mutableStateOf(false)
            activity.setContent {
                val source = rememberLayerBackdrop()
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Box(Modifier.fillMaxSize().layerBackdrop(source)) {
                        Row(Modifier.fillMaxSize()) {
                            Spacer(Modifier.weight(1f).fillMaxHeight().background(if (swapped) Color.Blue else Color.Red))
                            Spacer(Modifier.weight(1f).fillMaxHeight().background(if (swapped) Color.Red else Color.Blue))
                        }
                        Spacer(Modifier.align(Alignment.Center).offset(y = (-37).dp).size(250.dp, 12.dp).background(Color.Green))
                    }
                    Spacer(Modifier.size(240.dp, 60.dp).opticalGlass(if (solid) null else source, Color.White))
                }
            }
            val root = activity.window.decorView
            val first = frame(root, "fixture")
            val view = activity.findViewById<View>(android.R.id.content)
            val position = IntArray(2)
            view.getLocationInWindow(position)
            val x = position[0] + view.width / 2
            val y = position[1] + view.height / 2
            assertNotEquals(first.getPixel(x - 40, y), first.getPixel(x + 40, y))
            val edge = first.getPixel(x, y - 28)
            assertTrue("Outside stripe reaches the rim", android.graphics.Color.green(edge) > 100)
            swapped = true
            val next = frame(root, "moved")
            assertNotEquals(first.getPixel(x - 40, y), next.getPixel(x - 40, y))
            solid = true
            val flat = frame(root, "solid")
            assertEquals(flat.getPixel(x - 40, y), flat.getPixel(x + 40, y))
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test fun slideCommitsOnceAndCancelDoesNotNavigate() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        try {
            controller.windowFocusChanged(true)
            val activity = controller.get()
            val commits = mutableListOf<Int>()
            activity.setContent {
                MyApplicationTheme {
                    var selected by remember { mutableIntStateOf(0) }
                    val scene = rememberLayerBackdrop()
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Spacer(Modifier.matchParentSize().layerBackdrop(scene).background(
                            androidx.compose.ui.graphics.Brush.horizontalGradient(
                                listOf(Color(0xFF064B58), Color(0xFF17223A), Color(0xFF6845AF)))))
                        GlassSelector(listOf("Encrypt", "Decrypt", "About"), selected, {
                            commits.add(it)
                            selected = it
                        }, Modifier.width(360.dp).height(66.dp), source = scene)
                    }
                }
            }
            val root = activity.window.decorView
            val resting = frame(root, "tabs")
            val content = activity.findViewById<View>(android.R.id.content)
            val pos = IntArray(2)
            content.getLocationInWindow(pos)
            val y = pos[1] + content.height / 2f
            val start = android.os.SystemClock.uptimeMillis()
            fun event(action: Int, x: Float) {
                val e = MotionEvent.obtain(start, android.os.SystemClock.uptimeMillis(), action, x, y, 0)
                root.dispatchTouchEvent(e)
                e.recycle()
            }
            event(MotionEvent.ACTION_DOWN, 76f)
            frame(root, "held")
            event(MotionEvent.ACTION_MOVE, 257f)
            val dragged = frame(root, "dragged")
            val targetX = pos[0] + 265
            assertNotEquals("The lens should cover the middle-right region during a drag",
                resting.getPixel(targetX, y.toInt() - 13), dragged.getPixel(targetX, y.toInt() - 13))
            assertTrue(commits.isEmpty())
            event(MotionEvent.ACTION_UP, 330f)
            assertEquals(listOf(2), commits)
            event(MotionEvent.ACTION_DOWN, 204f)
            event(MotionEvent.ACTION_CANCEL, 204f)
            assertEquals(listOf(2), commits)
            event(MotionEvent.ACTION_DOWN, 205f)
            event(MotionEvent.ACTION_UP, 205f)
            assertEquals(listOf(2, 1), commits)
            assertEquals(2, slotAt(5f, 360f, 3, true))
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test fun editorRenders() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        try {
            controller.windowFocusChanged(true)
            val image = frame(controller.get().window.decorView, "editor")
            assertNotEquals(image.getPixel(55, 210), image.getPixel(345, 620))
        } finally {
            controller.pause().stop().destroy()
        }
    }
}
