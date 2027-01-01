package app.flint

import android.content.Context
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestName
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.io.File
import java.util.regex.Pattern

/**
 * 像用户一样操作界面，连的是真实的服务端（见 scripts/ci_server.sh）。每一步截图。
 * 用 -e pkg app.flint 可以测压缩过的 release 包；按名字顺序执行，后面的用例接着前面的状态。
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class FlowTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val args = InstrumentationRegistry.getArguments()
    private val context: Context = instrumentation.targetContext
    private val device = UiDevice.getInstance(instrumentation)
    private val pkg = args.getString("pkg") ?: context.packageName
    private val server = args.getString("server") ?: "http://10.0.2.2:4533"
    private val inProcess = pkg == context.packageName
    private val shots = File(context.getExternalFilesDir(null), if (inProcess) "shots" else "shots-release").apply { mkdirs() }

    @Before
    fun open() {
        // 播放进度一直在动，界面永远不会空闲，不必等满默认的 10 秒
        Configurator.getInstance().waitForIdleTimeout = 300
        // 用命令启动：应用之间互相看不见，拿不到 release 包的启动方式。标志位是“新任务 + 清空任务”
        device.executeShellCommand("am start -W -f 0x10008000 -n $pkg/app.flint.MainActivity")
        assertTrue(device.wait(Until.hasObject(By.pkg(pkg)), 15_000))
    }

    @get:Rule val test = TestName()

    /**
     * 等不到时先截图，再清掉界面信息的缓存重试一次。UiAutomator 偶尔拿着旧缓存，屏幕上已经变了它却看不见。
     * 清完能找到就是工具的问题，记进日志；仍找不到才是应用的问题。
     */
    private fun <R> withFreshCache(what: String, attempt: () -> R?): R? {
        attempt()?.let { return it }
        device.takeScreenshot(File(shots, "miss-${test.methodName}-$what.png"))
        clearCache()
        return attempt()?.also { Log.w("FlowTest", "界面缓存过期：${test.methodName} $what") }
    }

    private fun clearCache() {
        if (Build.VERSION.SDK_INT >= 34) instrumentation.uiAutomation.clearCache()
    }

    private fun shot(name: String) {
        Thread.sleep(900)
        device.takeScreenshot(File(shots, "$name.png"))
    }

    private fun containing(text: String): Pattern = Pattern.compile(".*" + Pattern.quote(text) + ".*", Pattern.DOTALL)

    private fun find(selectors: List<BySelector>, timeout: Long): UiObject2? {
        selectors.forEach { it.pkg(pkg) }
        val end = System.currentTimeMillis() + timeout
        var fresh = System.currentTimeMillis()
        do {
            selectors.forEach { s -> device.findObject(s)?.let { return it } }
            Thread.sleep(150)
            // 屏幕底部的提示只显示 4 秒，等到最后才清缓存就来不及了
            if (System.currentTimeMillis() - fresh > 1_000) {
                clearCache()
                fresh = System.currentTimeMillis()
            }
        } while (System.currentTimeMillis() < end)
        return null
    }

    /** 按看得见的文字或图标的说明找。先找完全一致的，再找包含的。 */
    private fun see(text: String, timeout: Long = 20_000): UiObject2 {
        val found = withFreshCache(text) {
            find(listOf(By.text(text), By.desc(text), By.text(containing(text)), By.desc(containing(text))), timeout)
        }
        assertNotNull("界面上没有「$text」", found)
        return found!!
    }

    private fun gone(text: String) {
        val gone = withFreshCache("没消失-$text") { device.wait(Until.gone(By.pkg(pkg).text(containing(text))), 20_000).takeIf { it } }
        assertNotNull("「$text」一直没消失", gone)
    }

    private fun tap(text: String) = see(text).click()
    private fun tapExact(text: String) =
        checkNotNull(withFreshCache(text) { find(listOf(By.text(text), By.desc(text)), 20_000) }) { "界面上没有「$text」" }.click()

    private fun type(index: Int, text: String) {
        device.wait(Until.hasObject(By.clazz("android.widget.EditText")), 10_000)
        device.findObjects(By.clazz("android.widget.EditText"))[index].text = text
    }

    private fun tab(name: String) {
        checkNotNull(device.wait(Until.findObjects(By.pkg(pkg).text(name)), 10_000)).maxBy { it.visibleBounds.top }.click()
        Thread.sleep(600)
    }

    /** 上下滑动，从屏幕高度的 from 处滑到 to 处。列表还在惯性滚动时点击只会让它停下，所以等它停稳。 */
    private fun swipe(from: Float, to: Float) {
        val x = device.displayWidth / 2
        device.swipe(x, (device.displayHeight * from).toInt(), x, (device.displayHeight * to).toInt(), 30)
        Thread.sleep(1_000)
    }

    private fun playing() = device.executeShellCommand("dumpsys media_session").contains(Regex("state=PLAYING|state=3"))

    private fun awaitPlaying() {
        repeat(60) {
            if (playing()) return
            Thread.sleep(250)
        }
        error("20 秒内没有开始播放")
    }

    /** 播放栏上除按钮以外的地方都能打开播放页。 */
    private fun openPlayer() {
        val next = see("下一首").visibleBounds
        device.click(device.displayWidth / 3, next.centerY())
        see("收起")
    }

    @Test
    fun a_登录() {
        see("连上你的")
        type(0, server)
        type(1, "admin")
        type(2, "wrong")
        shot("01-login")
        tapExact("登录")
        see("用户名或密码不对")
        type(2, "flint123")
        tapExact("登录")
        see("最近添加", 30_000)
        see("随便听听")
        shot("02-home")
    }

    @Test
    fun b_播放() {
        tab("曲库")
        tap("晨光")
        awaitPlaying()
        see("暂停")
        shot("03-mini-player")
        openPlayer()
        shot("04-now-playing")
        tapExact("歌词")
        see("第一缕光落在窗台上")
        Thread.sleep(6_000)
        shot("05-lyrics")
        tapExact("封面")
        tapExact("播放队列")
        see("播放队列 ·")
        shot("06-queue")
        device.pressBack()
        // 连续切歌，产生跳过记录
        repeat(3) {
            Thread.sleep(2_000)
            tapExact("下一首")
        }
        awaitPlaying()
        tapExact("暂停")
        see("播放")
    }

    @Test
    fun c_标签和收藏() {
        tab("曲库")
        see("歌曲")
        shot("07-library")
        tap("晨光 的更多操作")
        see("下一首播放")
        shot("08-song-menu")
        tapExact("收藏")
        tap("晨光 的更多操作")
        see("取消收藏")
        tapExact("标签")
        see("新标签")
        type(0, "跑步")
        tapExact("添加标签")
        see("跑步")
        shot("09-labels")
    }

    @Test
    fun d_曲库分类() {
        tab("曲库")
        tapExact("专辑")
        see("清晨集")
        shot("10-albums")
        tap("清晨集")
        see("全部播放")
        shot("11-album")
        device.pressBack()
        tapExact("标签")
        tap("跑步")
        see("晨光")
        shot("12-label")
        device.pressBack()
        tapExact("歌曲")
        type(0, "海")
        gone("晨光")
        see("海")
        shot("13-search")
    }

    @Test
    fun e_改名后收藏还在() {
        tab("曲库")
        see("晨光")
        tap("晨光 的更多操作")
        tapExact("改歌曲信息")
        see("歌名")
        type(0, "晨光（改名）")
        shot("14-edit")
        tapExact("保存")
        see("已保存", 60_000)
        see("晨光（改名）")
        tap("晨光（改名） 的更多操作")
        see("取消收藏")
        shot("15-renamed")
    }

    @Test
    fun f_回收站() {
        tab("曲库")
        tap("暗涌 的更多操作")
        see("看专辑")
        val item = see("移到回收站")
        item.click()
        see("可以在")
        checkNotNull(device.wait(Until.findObjects(By.pkg(pkg).text("移到回收站")), 5_000)).last().click()
        see("已移到回收站")
        tab("我的")
        shot("16-me")
        tap("回收站")
        see("暗涌")
        shot("17-trash")
        tapExact("恢复 暗涌")
        see("已恢复", 60_000)
        see("回收站是空的")
        device.pressBack()
        tab("曲库")
        see("暗涌")
    }

    @Test
    fun g_上传() {
        assumeTrue("文件选择器的界面各机型不同，直接交给应用上传", inProcess)
        val song = File(context.cacheDir, "手机里的歌.mp3")
        instrumentation.context.assets.open("upload.mp3").use { input -> song.outputStream().use(input::copyTo) }
        tab("我的")
        tap("上传歌曲")
        see("只有你自己能听到")
        instrumentation.runOnMainSync { context.app.uploads.add(listOf(Uri.fromFile(song)), personal = true) }
        see("已传到我的库", 60_000)
        shot("18-upload")
        // 再传一次，不会重复保存
        repeat(20) {
            instrumentation.runOnMainSync { context.app.libraryChanged() }
            Thread.sleep(500)
        }
        instrumentation.runOnMainSync { context.app.uploads.add(listOf(Uri.fromFile(song)), personal = true) }
        see("已经有这首歌", 60_000)
        device.pressBack()
        tab("曲库")
        type(0, "掌心")
        see("掌心的温度")
        shot("19-uploaded")
    }

    @Test
    fun g_整理文件夹() {
        tab("曲库")
        tapExact("文件夹")
        tap("Music Library")
        see("夜行电台")
        tapExact("新建文件夹")
        type(0, "精选")
        tapExact("新建")
        see("精选")
        shot("19-files")

        // 剪切一首歌，放进新文件夹，再改名
        tapExact("林间")
        tapExact("清晨集")
        tapExact("01 晨光.mp3 的更多操作")
        see("歌曲操作")
        shot("19-file-menu")
        tapExact("剪切")
        see("已剪切 1 项")
        tapExact("Music Library")
        tapExact("精选")
        shot("19-paste")
        tapExact("粘贴到这里")
        see("01 晨光.mp3")
        gone("已剪切 1 项")
        tapExact("01 晨光.mp3 的更多操作")
        tapExact("改名")
        type(0, "晨光 精选版")
        tapExact("确定")
        see("晨光 精选版.mp3")
        shot("19-renamed-file")
        device.pressBack()

        // 多选
        tapExact("南风站")
        tapExact("海边来信")
        see("01 海.mp3").longClick()
        see("已选 1 项")
        tapExact("02 灯塔.mp3")
        see("已选 2 项")
        shot("19-selected")
        device.pressBack()
        see("02 灯塔.mp3 的更多操作")
        tapExact("Music Library")

        // 删掉整个文件夹，再从回收站恢复里面的歌
        tapExact("Paper Kites Club 的更多操作")
        tapExact("移到回收站")
        see("文件夹里的歌也会一起移走")
        tapExact("移到回收站")
        see("已移到回收站")
        gone("Paper Kites Club")
        tab("我的")
        tap("回收站")
        tap("恢复 Slow Letters")
        see("已恢复", 60_000)
        see("回收站是空的")
    }

    @Test
    fun h_分析() {
        tab("分析")
        see("听完")
        shot("20-stats")
        see("常跳过")
        swipe(0.66f, 0.16f)
        see("什么时候听")
        shot("21-stats-more")
        swipe(0.25f, 0.8f)
        tap("常跳过")
        see("次里跳过")
        tapExact("选择")
        tap("次里跳过")
        see("已选 1 首")
        shot("22-skipped")
        device.pressBack()

        // 试听要能放出声音，进度条会动
        tapExact("待处理")
        see("点封面试听")
        see("像不喜欢")
        tap("试听 ")
        see("试听进度")
        see("暂停试听")
        see("0:02")
        shot("22-review")
    }

    /** 往下翻，直到它出现在不会被播放栏挡住的地方。 */
    private fun scrollTo(text: String): UiObject2 {
        repeat(8) {
            find(listOf(By.desc(text)), 2_000)?.let { if (it.visibleBounds.centerY() < device.displayHeight * 0.68) return it }
            swipe(0.6f, 0.35f)
        }
        error("翻到底也没有「$text」")
    }

    @Test
    fun h_待处理() {
        assumeTrue("会改数据，只在调试包上跑一遍", inProcess)
        // 首页也能进
        tapExact("待处理")
        scrollTo("把「灯塔」标为听烦了")
        see("像听烦了")
        shot("22-tired")
        tapExact("把「灯塔」标为听烦了")
        device.pressBack()

        tab("分析")
        tapExact("待处理")
        val dislike = "把「末班车」标为不喜欢"
        scrollTo(dislike)
        tapExact("试听 末班车")
        see("暂停试听 末班车")
        see("0:02")
        scrollTo(dislike).click()
        // 处理完正在听的，自动试听下一首
        see("暂停试听 ")
        assertNull("处理过的要从列表消失", find(listOf(By.desc(dislike)), 1_000))
        device.pressBack()

        tapExact("不喜欢")
        see("末班车")
        shot("22-disliked")
        device.pressBack()
        tapExact("听烦了")
        see("歇到")
        see("灯塔")
        shot("22-resting")
    }

    @Test
    fun i_深色() {
        device.executeShellCommand("cmd uimode night yes")
        try {
            Thread.sleep(2_000)
            tab("今天")
            see("最近添加")
            shot("23-dark-home")
            if (find(listOf(By.desc("下一首")), 3_000) == null) {
                tab("曲库")
                tap("晨光")
                awaitPlaying()
            }
            openPlayer()
            shot("24-dark-playing")
        } finally {
            device.executeShellCommand("cmd uimode night no")
        }
    }

    @Test
    fun j_退出登录() {
        tab("我的")
        repeat(3) { swipe(0.66f, 0.16f) }
        tapExact("退出登录")
        tapExact("退出")
        see("连上你的")
        assertNull("退出后不该还有播放栏", find(listOf(By.desc("下一首")), 1_000))
    }
}
