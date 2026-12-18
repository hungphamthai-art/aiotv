package vn.aio.core.designsystem

/**
 * Performance mode (P10), set by the app from Settings: trades transitions and artwork size for
 * smoothness on weak TV boxes. Read at draw/animation time, so a change applies immediately.
 */
object Motion {
    /** 1 = Đẹp nhất, 2 = Cân bằng, 3 = Mượt nhất */
    @Volatile var level: Int = 2

    val focusMs get() = when (level) { 1 -> 170; 3 -> 0; else -> 130 }
    val focusScale get() = if (level == 3) 1.06f else 1.08f
    val backdropFadeMs get() = when (level) { 1 -> 450; 3 -> 0; else -> 280 }
    val backdropW get() = when (level) { 1 -> 1920; 3 -> 960; else -> 1280 }
    val backdropH get() = when (level) { 1 -> 1080; 3 -> 540; else -> 720 }
    val extraPages get() = when (level) { 3 -> 2; else -> 4 }
}
