package app.flint.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow

enum class Theme(val title: String) { System("跟随系统"), Light("浅色"), Dark("深色") }

/** 曲库里显示哪些歌。管理员在服务端能看到所有人的个人库，这里默认不混进来。 */
enum class Source(val title: String) {
    All("全部"), Mine("我的"), Public("公共");

    fun pick(libraries: List<Library>): List<Int> = libraries.filter {
        when (this) {
            All -> it.mine || !it.personal
            Mine -> it.mine
            Public -> !it.personal
        }
    }.map { it.id }
}

class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    val theme = MutableStateFlow(enumPref("theme", Theme.System))
    val source = MutableStateFlow(enumPref("source", Source.All))

    /** 播放码率上限（kbps），0 为原始音质 */
    val bitRate = MutableStateFlow(prefs.getInt("bitRate", 0))

    /** 边听边存的空间上限（MB），改后重启应用生效 */
    val cacheMb = MutableStateFlow(prefs.getInt("cacheMb", 1024))

    fun setTheme(value: Theme) = save(theme, value) { putString("theme", value.name) }
    fun setSource(value: Source) = save(source, value) { putString("source", value.name) }
    fun setBitRate(value: Int) = save(bitRate, value) { putInt("bitRate", value) }
    fun setCacheMb(value: Int) = save(cacheMb, value) { putInt("cacheMb", value) }

    private fun <T> save(flow: MutableStateFlow<T>, value: T, put: android.content.SharedPreferences.Editor.() -> Unit) {
        flow.value = value
        prefs.edit().apply(put).apply()
    }

    private inline fun <reified T : Enum<T>> enumPref(key: String, default: T): T =
        enumValues<T>().firstOrNull { it.name == prefs.getString(key, null) } ?: default
}
