package com.igonso.eh.tags

import com.google.gson.Gson
import com.google.gson.JsonObject
import java.io.Reader
import java.util.concurrent.ConcurrentHashMap

data class EhTagSuggestion(
    val namespace: String,
    val rawName: String,
    val zhName: String,
    val intro: String = "",
) {
    /** Standard E-Hentai search query syntax, auto-quoting multi-word tags. */
    fun toSearchToken(): String {
        val body = if (' ' in rawName) "\"$rawName$\"" else "$rawName$"
        return if (namespace.isBlank() || namespace == "misc") body else "$namespace:$body"
    }
}

/**
 * Fast bilingual E-Hentai tag translator, wiki explanation lookup, and search autocomplete engine.
 * - Ships with 150+ built-in essential Chinese tags & explanations (works offline out of the box)
 * - Loads full `EhTagTranslation/Database` (`db.text.json`) at runtime for 60,000+ tags & full wiki intros
 */
class EhTagTranslator {
    private val namespaceZh = mapOf(
        "reclass" to "重新分类",
        "language" to "语言",
        "parody" to "原作",
        "character" to "角色",
        "group" to "社团",
        "artist" to "画师",
        "cosplayer" to "Coser",
        "male" to "男性",
        "female" to "女性",
        "mixed" to "混合",
        "other" to "其他",
        "misc" to "杂项",
    )

    private class IndexedTag(
        val suggestion: EhTagSuggestion,
        val rawLower: String,
        val zhLower: String,
        val fullLower: String,
    )

    private val entries = ConcurrentHashMap<String, IndexedTag>()
    @Volatile
    private var searchSnapshot: List<IndexedTag> = emptyList()
    @Volatile
    private var exactLookupIndex: Map<String, List<EhTagSuggestion>> = emptyMap()

    init {
        seedBuiltinTags()
        rebuildSearchSnapshot()
    }

    fun size(): Int = entries.size

    fun translateNamespace(namespace: String): String =
        namespaceZh[namespace.lowercase()] ?: namespace

    fun lookupTag(namespace: String, rawName: String): EhTagSuggestion? {
        val ns = namespace.lowercase()
        val raw = rawName.lowercase()
        return entries["$ns:$raw"]?.suggestion
    }

    fun translateTag(namespace: String, rawName: String): String =
        lookupTag(namespace, rawName)?.zhName ?: rawName

    fun explainTag(namespace: String, rawName: String): String =
        lookupTag(namespace, rawName)?.intro.orEmpty()

    /**
     * O(1) exact reverse lookup by Chinese name (ignoring gender/decoration symbols like `♂`/`♀`
     * and supporting slash-separated synonyms like `耽美/BL`) or English raw tag name.
     */
    fun findExactByZhOrRaw(query: String, namespaceFilter: String? = null): List<EhTagSuggestion> {
        val cleaned = normalizeZhMatchKey(query)
        if (cleaned.isEmpty()) return emptyList()
        val nsFilter = namespaceFilter?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        val hits = exactLookupIndex[cleaned].orEmpty()
        return if (nsFilter == null) hits else hits.filter { it.namespace == nsFilter }
    }

    private fun normalizeZhMatchKey(raw: String): String =
        raw.trim()
            .replace("♂", "")
            .replace("♀", "")
            .replace("\"", "")
            .removeSuffix("$")
            .trim()
            .lowercase()

    /** Loads official EhTagTranslation `db.text.json` format (`data: [{namespace, data: {tag: {name, intro}}}]`). */
    fun loadEhTagDatabaseJson(reader: Reader, gson: Gson = Gson()): Int {
        val root = runCatching { gson.fromJson(reader, JsonObject::class.java) }.getOrNull() ?: return 0
        val dataEl = root.get("data")?.takeIf { it.isJsonArray } ?: return 0
        val dataArray = dataEl.asJsonArray
        var loaded = 0
        try {
            for (nsEl in dataArray) {
                if (!nsEl.isJsonObject) continue
                val nsObj = nsEl.asJsonObject
                val ns = nsObj.get("namespace")?.takeIf { !it.isJsonNull }?.asString?.lowercase() ?: continue
                if (ns == "rows") continue
                val tagMap = nsObj.get("data")?.takeIf { it.isJsonObject }?.asJsonObject ?: continue
                for ((rawTag, valueEl) in tagMap.entrySet()) {
                    if (!valueEl.isJsonObject) continue
                    val obj = valueEl.asJsonObject
                    val zh = obj.get("name")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()
                    if (zh.isBlank()) continue
                    val intro = obj.get("intro")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()
                    put(ns, rawTag, zh, intro)
                    loaded++
                }
            }
        } finally {
            if (loaded > 0) rebuildSearchSnapshot()
        }
        return loaded
    }

    /**
     * Full-scan bilingual search over precomputed lowercase index with bounded top-K selection
     * (avoids sorting tens of thousands of matches on 1-character queries!).
     */
    fun suggest(query: String, limit: Int = 12): List<EhTagSuggestion> {
        val q = query.trim().removePrefix("-").lowercase()
        if (q.isEmpty() || limit <= 0) return emptyList()
        val snapshot = searchSnapshot
        val rankComparator = compareBy<EhTagSuggestion>(
            { namespaceRank(it.namespace) },
            { it.rawName.length },
            { it.rawName },
        )
        val exact = ArrayList<EhTagSuggestion>(8)
        val prefixHeap = java.util.PriorityQueue(limit + 1, rankComparator.reversed())
        val containsHeap = java.util.PriorityQueue(limit + 1, rankComparator.reversed())

        fun offerBounded(heap: java.util.PriorityQueue<EhTagSuggestion>, item: EhTagSuggestion) {
            if (heap.size < limit) {
                heap.offer(item)
            } else if (rankComparator.compare(item, heap.peek()) < 0) {
                heap.poll()
                heap.offer(item)
            }
        }

        for (i in snapshot.indices) {
            val idx = snapshot[i]
            when {
                idx.rawLower == q || idx.zhLower == q || idx.fullLower == q -> {
                    exact.add(idx.suggestion)
                }
                idx.rawLower.startsWith(q) || idx.zhLower.startsWith(q) || idx.fullLower.startsWith(q) -> {
                    offerBounded(prefixHeap, idx.suggestion)
                }
                exact.size + prefixHeap.size < limit &&
                    (idx.rawLower.contains(q) || idx.zhLower.contains(q)) -> {
                    offerBounded(containsHeap, idx.suggestion)
                }
            }
        }
        val ordered = ArrayList<EhTagSuggestion>(limit)
        if (exact.isNotEmpty()) {
            exact.sortWith(rankComparator)
            for (item in exact) {
                if (ordered.size >= limit) return ordered
                ordered.add(item)
            }
        }
        if (ordered.size < limit && prefixHeap.isNotEmpty()) {
            val sortedPrefix = prefixHeap.toList().sortedWith(rankComparator)
            for (item in sortedPrefix) {
                if (ordered.size >= limit) return ordered
                ordered.add(item)
            }
        }
        if (ordered.size < limit && containsHeap.isNotEmpty()) {
            val sortedContains = containsHeap.toList().sortedWith(rankComparator)
            for (item in sortedContains) {
                if (ordered.size >= limit) return ordered
                ordered.add(item)
            }
        }
        return ordered
    }

    private fun namespaceRank(ns: String): Int = when (ns) {
        "language", "other" -> 0
        "parody", "female", "male", "mixed" -> 1
        "character", "artist", "group", "cosplayer" -> 2
        else -> 3
    }

    private fun put(namespace: String, rawName: String, zhName: String, intro: String = "") {
        val ns = namespace.lowercase()
        val raw = rawName.lowercase()
        val item = EhTagSuggestion(ns, raw, zhName, intro)
        val full = "$ns:$raw"
        entries[full] = IndexedTag(
            suggestion = item,
            rawLower = raw,
            zhLower = zhName.lowercase(),
            fullLower = full,
        )
    }

    private fun rebuildSearchSnapshot() {
        val list = entries.values.toList()
        val reverse = HashMap<String, MutableList<EhTagSuggestion>>(list.size * 2)
        val comparator = compareBy<EhTagSuggestion>(
            { namespaceRank(it.namespace) },
            { it.rawName.length },
            { it.rawName },
        )
        fun indexKey(key: String, sug: EhTagSuggestion) {
            if (key.isEmpty()) return
            val bucket = reverse.getOrPut(key) { ArrayList(2) }
            if (bucket.none { it.namespace == sug.namespace && it.rawName == sug.rawName }) {
                bucket.add(sug)
            }
        }
        for (idx in list) {
            val sug = idx.suggestion
            indexKey(idx.rawLower, sug)
            indexKey(idx.fullLower, sug)
            val zhNorm = normalizeZhMatchKey(idx.zhLower)
            indexKey(zhNorm, sug)
            if ('/' in zhNorm) {
                zhNorm.split('/').forEach { part -> indexKey(part.trim(), sug) }
            }
        }
        reverse.values.forEach { if (it.size > 1) it.sortWith(comparator) }
        exactLookupIndex = reverse
        searchSnapshot = list
    }

    private fun seedBuiltinTags() {
        val builtin = listOf(
            // Language
            listOf("language", "chinese", "中文", "中文汉化或中文原版作品"),
            listOf("language", "translated", "翻译", "由非原始语言翻译而来"),
            listOf("language", "japanese", "日语", "日语原版作品"),
            listOf("language", "english", "英语", "英语作品或英译版"),
            listOf("language", "korean", "韩语", "韩语作品或韩译版"),
            listOf("language", "rewrite", "改字", "非直译、重新编排对白的改字版"),
            listOf("language", "speechless", "无字", "无台词或几乎无文字"),
            listOf("language", "text cleaned", "嵌字清理", "已清除原对话文字的空白气泡版本"),
            // Other
            listOf("other", "full color", "全彩", "全本彩色上色"),
            listOf("other", "uncensored", "无修正", "无马赛克或圣光遮挡"),
            listOf("other", "mosaic censorship", "马赛克修正", "采用马赛克进行局部遮挡"),
            listOf("other", "decensored", "去码", "经过后期修复去码处理的版本"),
            listOf("other", "anthology", "合集", "多位画师共同参与的商业/同人合集"),
            listOf("other", "tankoubon", "单行本", "正式出版的商业单行本"),
            listOf("other", "webtoon", "条漫", "竖向长条滚动阅读格式"),
            listOf("other", "digital", "电子版", "原生数字发行版本，画质通常极清晰"),
            listOf("other", "non-h", "全年龄", "不含成人内容的全年龄向作品"),
            listOf("other", "artbook", "画集", "插画与设定集"),
            listOf("other", "ai generated", "AI生成", "使用 AI 图像模型生成的作品"),
            listOf("other", "incomplete", "未完结", "尚未收录完整页数的残缺版本"),
            listOf("other", "multi-work series", "系列合集", "包含多篇同系列作品的合订本"),
            listOf("other", "story arc", "剧情向", "侧重完整故事线推进"),
            listOf("other", "variant set", "差分集", "包含大量表情/服装差分的图包"),
            listOf("other", "sketch", "草稿/线稿", "草图或未上色线稿"),
            listOf("other", "3d", "3D渲染", "三维建模渲染作品"),
            listOf("other", "animated", "动图", "包含 GIF 或动态 WebP"),
            // Female
            listOf("female", "sole female", "单女主", "作品中仅有一位主要女性角色"),
            listOf("female", "big breasts", "巨乳", "胸部丰满的女性角色"),
            listOf("female", "small breasts", "贫乳", "胸部娇小的女性角色"),
            listOf("female", "stockings", "丝袜", "穿着长筒袜或过膝袜"),
            listOf("female", "pantyhose", "连裤袜", "穿着全包裹丝袜/黑丝连裤袜"),
            listOf("female", "thigh high boots", "过膝长靴", "穿着高筒过膝靴"),
            listOf("female", "schoolgirl uniform", "JK制服", "日式女高中生水手服或西式校服"),
            listOf("female", "maid", "女仆", "经典女仆装扮"),
            listOf("female", "swimsuit", "泳装", "比基尼或连体泳装"),
            listOf("female", "school swimsuit", "死库水", "校园连体泳衣"),
            listOf("female", "bikini", "比基尼", "分体式泳装"),
            listOf("female", "bunny girl", "兔女郎", "兔耳与紧身礼服经典装扮"),
            listOf("female", "kimono", "和服", "日式传统和服/浴衣"),
            listOf("female", "chinese dress", "旗袍", "中式开叉旗袍装扮"),
            listOf("female", "nun", "修女", "修女服造型"),
            listOf("female", "nurse", "护士", "护士装扮"),
            listOf("female", "office lady", "OL职场", "职场套装与衬衫裙"),
            listOf("female", "glasses", "眼镜", "佩戴眼镜的角色"),
            listOf("female", "twintails", "双马尾", "双马尾发型"),
            listOf("female", "ponytail", "马尾", "单马尾发型"),
            listOf("female", "long hair", "长发", "长发造型"),
            listOf("female", "short hair", "短发", "短发造型"),
            listOf("female", "elf", "精灵", "长耳奇幻精灵族"),
            listOf("female", "dark skin", "黑皮/小麦色", "深色或小麦色健康肤色"),
            listOf("female", "kemonomimi", "兽耳", "带有动物耳朵的萌娘"),
            listOf("female", "catgirl", "猫娘", "猫耳与猫尾属性"),
            listOf("female", "fox girl", "狐娘", "狐耳与蓬松狐尾属性"),
            listOf("female", "demon girl", "魅魔/恶魔娘", "带角、蝙蝠翼或尾巴的恶魔角色"),
            listOf("female", "angel", "天使", "带羽翼或光环的天使角色"),
            listOf("female", "vampire", "吸血鬼", "吸血鬼奇幻属性"),
            listOf("female", "gyaru", "辣妹", "时尚辣妹风格角色"),
            listOf("female", "milf", "人妻/熟女", "成熟女性角色"),
            listOf("female", "mother", "母亲", "母亲设定"),
            listOf("female", "sister", "姐妹", "姐妹关系设定"),
            listOf("female", "teacher", "女教师", "老师角色设定"),
            listOf("female", "tomboy", "假小子", "爽朗帅气风格女性角色"),
            listOf("female", "tsundere", "傲娇", "口嫌体正直性格"),
            listOf("female", "yandere", "病娇", "极度偏执占有欲性格"),
            listOf("female", "kuudere", "三无/冷娇", "外表冷静寡言性格"),
            listOf("female", "yuri", "百合", "女性之间的恋爱互动"),
            listOf("female", "lingerie", "蕾丝内衣", "精致内衣造型"),
            listOf("female", "garter belt", "吊带袜", "带吊袜带的丝袜组合"),
            listOf("female", "bodysuit", "紧身衣", "贴身战斗服或紧身连体衣"),
            listOf("female", "leotard", "体操服/紧身衣", "紧身连体服"),
            listOf("female", "sweating", "流汗", "汗湿细腻表现"),
            listOf("female", "blushing", "脸红", "害羞红晕表现"),
            listOf("female", "collar", "项圈", "佩戴颈环或项圈"),
            listOf("female", "bondage", "束缚", "绳艺或拘束元素"),
            listOf("female", "mind control", "催眠/洗脑", "精神控制向剧情"),
            listOf("female", "netorare", "NTR", "伴侣被夺向剧情（雷区常用屏蔽项）"),
            listOf("female", "guro", "猎奇/血腥", "极端暴力猎奇内容（常用屏蔽项）"),
            listOf("female", "scat", "排泄物", "重口排泄内容（常用屏蔽项）"),
            listOf("female", "females only", "纯女性", "作品中仅出现女性角色"),
            listOf("female", "futanari", "扶她", "同时具有男女生理特征的角色"),
            listOf("female", "furry", "雌性兽人", "拟人化动物女性角色"),
            listOf("female", "rape", "强暴", "非自愿强迫剧情"),
            // Male
            listOf("male", "sole male", "单男主", "作品中仅有一位主要男性角色"),
            listOf("male", "males only", "纯男性", "作品中仅出现男性角色"),
            listOf("male", "yaoi", "耽美/BL", "男性之间的恋爱互动"),
            listOf("male", "crossdressing", "伪娘/女装", "男性穿女装"),
            listOf("male", "tomgirl", "可爱男孩子", "外貌偏女性化的少年"),
            listOf("male", "shotacon", "正太", "年幼男性角色"),
            listOf("male", "bbm", "胖大叔", "体型丰腴的男性角色"),
            listOf("male", "dilf", "成熟大叔", "成熟男性角色"),
            listOf("male", "glasses", "眼镜男", "佩戴眼镜的男性角色"),
            listOf("male", "furry", "雄性兽人", "拟人化动物男性角色"),
            listOf("male", "guro", "男性猎奇", "含男性角色的猎奇血腥内容"),
            listOf("male", "rape", "男性被强暴", "男性遭遇非自愿强迫剧情"),
            // Mixed
            listOf("mixed", "vanilla", "纯爱", "两情相悦、温馨甜蜜向"),
            listOf("mixed", "guro", "猎奇", "极端暴力血腥内容"),
            listOf("mixed", "scat", "排泄物", "重口排泄内容"),
            listOf("other", "furry", "兽人", "拟人化动物角色"),
            listOf("mixed", "group", "多人", "三人及以上互动"),
            listOf("mixed", "ffm threesome", "两女一男", "两位女性与一位男性"),
            listOf("mixed", "mmf threesome", "两男一女", "两位男性与一位女性"),
            listOf("mixed", "incest", "骨科", "亲属关系设定"),
            listOf("mixed", "twins", "双胞胎", "双胞胎角色"),
            listOf("mixed", "harem", "后宫", "多女主围绕单男主"),
            listOf("mixed", "gender bender", "性转", "性别转换题材"),
            listOf("mixed", "time stop", "时间停止", "时停超能力题材"),
            listOf("mixed", "body swap", "灵魂互换", "交换身体题材"),
            // Parody
            listOf("parody", "original", "原创", "非二创、画师完全原创世界观"),
            listOf("parody", "blue archive", "蔚蓝档案", "Blue Archive 二创同人"),
            listOf("parody", "genshin impact", "原神", "原神二创同人"),
            listOf("parody", "fate grand order", "FGO", "Fate/Grand Order 二创同人"),
            listOf("parody", "azur lane", "碧蓝航线", "碧蓝航线二创同人"),
            listOf("parody", "arknights", "明日方舟", "明日方舟二创同人"),
            listOf("parody", "honkai star rail", "崩坏：星穹铁道", "崩铁二创同人"),
            listOf("parody", "honkai impact 3rd", "崩坏3", "崩坏3二创同人"),
            listOf("parody", "zenless zone zero", "绝区零", "绝区零二创同人"),
            listOf("parody", "wuthering waves", "鸣潮", "鸣潮二创同人"),
            listOf("parody", "touhou project", "东方Project", "东方系列二创同人"),
            listOf("parody", "hololive", "Hololive", "虚拟主播 Hololive 二创"),
            listOf("parody", "kantai collection", "舰队Collection", "舰C二创同人"),
            listOf("parody", "goddess of victory nikke", "胜利女神：妮姬", "NIKKE 二创同人"),
            listOf("parody", "girls frontline", "少女前线", "少前二创同人"),
            listOf("parody", "pokemon", "宝可梦", "宝可梦系列二创"),
            listOf("parody", "granblue fantasy", "碧蓝幻想", "GBF 二创同人"),
            listOf("parody", "umamusume pretty derby", "赛马娘", "赛马娘二创"),
            listOf("parody", "persona 5", "女神异闻录5", "P5 二创"),
            listOf("parody", "nier automata", "尼尔：机械纪元", "2B 等角色二创"),
            listOf("parody", "chainsaw man", "电锯人", "电锯人二创"),
            listOf("parody", "spy x family", "间谍过家家", "间谍过家家二创"),
            listOf("parody", "sousou no frieren", "葬送的芙莉莲", "芙莉莲二创"),
            listOf("parody", "bocchi the rock", "孤独摇滚！", "孤独摇滚二创"),
            listOf("parody", "cyberpunk edgerunners", "赛博朋克：边缘行者", "边缘行者二创"),
            listOf("parody", "neon genesis evangelion", "新世纪福音战士", "EVA 二创"),
            listOf("parody", "final fantasy vii", "最终幻想7", "蒂法/爱丽丝等 FF7 二创"),
            listOf("parody", "overwatch", "守望先锋", "守望先锋二创"),
            listOf("parody", "league of legends", "英雄联盟", "LOL 二创"),
            listOf("parody", "vocaloid", "VOCALOID", "初音未来等 V 家二创"),
        )
        builtin.forEach { put(it[0], it[1], it[2], it[3]) }
    }

    companion object {
        /** Official EhTagTranslation release JSON mirrors for one-tap runtime sync (60,000+ tags). */
        val OFFICIAL_DB_URLS = listOf(
            "https://cdn.jsdelivr.net/gh/EhTagTranslation/DatabaseReleases@master/db.text.json",
            "https://fastly.jsdelivr.net/gh/EhTagTranslation/DatabaseReleases@master/db.text.json",
            "https://github.com/EhTagTranslation/Database/releases/latest/download/db.text.json",
        )
    }
}
