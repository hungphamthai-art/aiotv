package vn.songtv.app.music

import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES20
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.view.Choreographer
import android.view.TextureView
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

/**
 * Cinematic background scenes, drawn by the GPU (GLSL ES 2.0, every Android TV) on their own
 * thread into a TextureView whose buffer is a fraction of the screen (the compositor scales it up
 * for free — the scenes are soft and atmospheric, so this costs nothing visible and keeps a weak
 * TV GPU cool). Nothing here touches playback: the music never waits for a frame.
 *
 * Scene changes crossfade (old scene drawn under the new one with blending); pausing slows the
 * motion down to a gentle drift; [bass]/[level] come from the measured spectrum of what is
 * actually playing (0 when nothing can be measured — the scene then simply moves on its own).
 * A shader that fails to compile on a given GPU is reported through [onFail] so the screen falls
 * back to the artwork background for that scene instead of showing black.
 */
class AmbientRenderer(private val onFail: (String) -> Unit) : TextureView.SurfaceTextureListener {
    // ---- written from the UI thread, read by the render thread ----
    @Volatile var scene: String = Scenes.ALL.first().id
    @Volatile var r1 = 0.6f; @Volatile var g1 = 0.4f; @Volatile var b1 = 0.9f
    @Volatile var r2 = 0.2f; @Volatile var g2 = 0.5f; @Volatile var b2 = 0.9f
    @Volatile var bass = 0f; @Volatile var level = 0f
    @Volatile var brightness = 1f
    @Volatile var speed = 1f
    @Volatile var playing = true
    @Volatile var fps30 = false
    /** Fraction of the view's size the scene is rendered at. */
    @Volatile var scale = 0.34f
    /** Scene crossfade length (s). */
    @Volatile var fadeSec = 0.9f

    private var thread: HandlerThread? = null
    private var handler: Handler? = null
    private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
    private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE
    private val programs = HashMap<String, Int>()
    private val failed = HashSet<String>()
    private var quad: FloatBuffer? = null
    private var w = 0; private var h = 0
    private var time = 0.0
    private var lastNs = 0L
    private var motion = 1f
    private var frameNo = 0L
    // crossfade state
    private var shown: String? = null
    private var prev: String? = null
    private var mix = 1f

    private val frame = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (eglSurface == EGL14.EGL_NO_SURFACE) return
            Choreographer.getInstance().postFrameCallback(this)
            frameNo++
            if (fps30 && frameNo % 2L == 1L) return
            draw(frameTimeNanos)
        }
    }

    override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
        val t = HandlerThread("ambient", android.os.Process.THREAD_PRIORITY_DISPLAY).also { it.start() }
        thread = t
        handler = Handler(t.looper).also { hd ->
            hd.post {
                runCatching { setup(st, width, height) }.onFailure { Log.w("Ambient", "EGL setup failed", it); onFail("*"); return@post }
                Choreographer.getInstance().postFrameCallback(frame)
            }
        }
    }

    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) {
        handler?.post { sizeTo(st, width, height) }
    }

    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
        val hd = handler ?: return true
        val done = java.util.concurrent.CountDownLatch(1)
        hd.post {
            Choreographer.getInstance().removeFrameCallback(frame)
            teardown()
            done.countDown()
        }
        runCatching { done.await(500, java.util.concurrent.TimeUnit.MILLISECONDS) }
        thread?.quitSafely(); thread = null; handler = null
        return true
    }

    override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}

    private fun sizeTo(st: SurfaceTexture, width: Int, height: Int) {
        w = (width * scale).toInt().coerceAtLeast(64); h = (height * scale).toInt().coerceAtLeast(36)
        st.setDefaultBufferSize(w, h)
    }

    private fun setup(st: SurfaceTexture, width: Int, height: Int) {
        sizeTo(st, width, height)
        eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        val v = IntArray(2); check(EGL14.eglInitialize(eglDisplay, v, 0, v, 1))
        val attrs = intArrayOf(
            EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, EGL14.EGL_NONE,
        )
        val configs = arrayOfNulls<EGLConfig>(1); val n = IntArray(1)
        check(EGL14.eglChooseConfig(eglDisplay, attrs, 0, configs, 0, 1, n, 0) && n[0] > 0)
        eglContext = EGL14.eglCreateContext(eglDisplay, configs[0], EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
        check(eglContext != EGL14.EGL_NO_CONTEXT)
        eglSurface = EGL14.eglCreateWindowSurface(eglDisplay, configs[0], st, intArrayOf(EGL14.EGL_NONE), 0)
        check(eglSurface != EGL14.EGL_NO_SURFACE)
        check(EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext))
        quad = ByteBuffer.allocateDirect(8 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
            .put(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)).also { it.position(0) }
    }

    private fun teardown() {
        if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
            programs.values.forEach { if (it > 0) GLES20.glDeleteProgram(it) }
            programs.clear()
            EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            if (eglSurface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(eglDisplay, eglSurface)
            if (eglContext != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(eglDisplay, eglContext)
            EGL14.eglTerminate(eglDisplay)
        }
        eglDisplay = EGL14.EGL_NO_DISPLAY; eglContext = EGL14.EGL_NO_CONTEXT; eglSurface = EGL14.EGL_NO_SURFACE
    }

    private fun program(id: String): Int {
        programs[id]?.let { return it }
        if (id in failed) return 0
        val src = Scenes.byId(id)?.glsl ?: return 0
        val p = runCatching { link(VERT, Scenes.HEADER + src + Scenes.MAIN) }.getOrElse {
            Log.w("Ambient", "scene $id failed: ${it.message}")
            failed += id; onFail(id); 0
        }
        programs[id] = p
        return p
    }

    private fun compile(type: Int, src: String): Int {
        val s = GLES20.glCreateShader(type)
        GLES20.glShaderSource(s, src); GLES20.glCompileShader(s)
        val ok = IntArray(1); GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0)
        if (ok[0] == 0) { val log = GLES20.glGetShaderInfoLog(s); GLES20.glDeleteShader(s); error(log) }
        return s
    }

    private fun link(vs: String, fs: String): Int {
        val v = compile(GLES20.GL_VERTEX_SHADER, vs); val f = compile(GLES20.GL_FRAGMENT_SHADER, fs)
        val p = GLES20.glCreateProgram()
        GLES20.glAttachShader(p, v); GLES20.glAttachShader(p, f)
        GLES20.glBindAttribLocation(p, 0, "pos")
        GLES20.glLinkProgram(p)
        GLES20.glDeleteShader(v); GLES20.glDeleteShader(f)
        val ok = IntArray(1); GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, ok, 0)
        if (ok[0] == 0) { val log = GLES20.glGetProgramInfoLog(p); GLES20.glDeleteProgram(p); error(log) }
        return p
    }

    private fun draw(now: Long) {
        val dt = if (lastNs == 0L) 0f else ((now - lastNs) / 1e9f).coerceIn(0f, 0.1f); lastNs = now
        // Pause: the motion slows to a gentle drift (never a hard stop), and comes back smoothly.
        val goal = if (playing) 1f else 0.18f
        motion += (goal - motion) * (dt * 1.2f).coerceAtMost(1f)
        time += dt * motion * speed
        if (time > 3600.0) time -= 3600.0 // keeps float precision on the GPU

        val want = scene
        if (want != shown) { prev = shown; shown = want; mix = if (prev == null) 1f else 0f }
        if (mix < 1f) mix = (mix + dt / fadeSec.coerceIn(0.3f, 2f)).coerceAtMost(1f)

        GLES20.glViewport(0, 0, w, h)
        GLES20.glClearColor(0f, 0f, 0f, 1f); GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        val p = prev
        if (mix < 1f && p != null) { pass(p, 1f) }
        GLES20.glEnable(GLES20.GL_BLEND); GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        pass(want, smooth(mix))
        GLES20.glDisable(GLES20.GL_BLEND)
        EGL14.eglSwapBuffers(eglDisplay, eglSurface)
    }

    private fun smooth(x: Float) = x * x * (3 - 2 * x)

    private fun pass(id: String, alpha: Float) {
        val prog = program(id); if (prog == 0) return
        GLES20.glUseProgram(prog)
        GLES20.glUniform2f(GLES20.glGetUniformLocation(prog, "R"), w.toFloat(), h.toFloat())
        GLES20.glUniform1f(GLES20.glGetUniformLocation(prog, "T"), time.toFloat())
        GLES20.glUniform3f(GLES20.glGetUniformLocation(prog, "A"), r1, g1, b1)
        GLES20.glUniform3f(GLES20.glGetUniformLocation(prog, "B"), r2, g2, b2)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(prog, "BASS"), bass)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(prog, "LVL"), level)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(prog, "BRIGHT"), brightness)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(prog, "ALPHA"), alpha)
        GLES20.glEnableVertexAttribArray(0)
        GLES20.glVertexAttribPointer(0, 2, GLES20.GL_FLOAT, false, 0, quad)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
    }

    companion object {
        private const val VERT = "attribute vec2 pos; void main(){ gl_Position = vec4(pos, 0.0, 1.0); }"
    }
}
