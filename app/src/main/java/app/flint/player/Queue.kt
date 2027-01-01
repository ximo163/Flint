package app.flint.player

import app.flint.data.Song

/**
 * 从一串歌组出播放队列，返回队列和从第几首开始。
 * [start] 是用户点的那首，点了就一定放；没点具体哪首时为 null。[skip] 里的其他歌不放，除非全都在里面。
 */
fun buildQueue(songs: List<Song>, start: Int?, skip: Set<String>): Pair<List<Song>, Int> {
    val kept = songs.filterIndexed { i, song -> i == start || song.id !in skip }
    if (kept.isEmpty()) return songs to 0
    return kept to (start?.let { at -> songs.take(at).count { it.id !in skip } } ?: 0)
}
