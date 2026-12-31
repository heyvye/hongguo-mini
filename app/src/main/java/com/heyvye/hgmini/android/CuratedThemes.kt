package com.heyvye.hgmini

/*
 * 精选题材与筛选项对齐规则移植自 lvguo-core 宿主端 web-ui/pc/landpage.js。
 * 这些定义属于宿主端分类页，不需要 Core 侧新增 action。
 */

internal val CURATED_DETAIL_KEYS = listOf("theme", "setting", "background")
internal val CURATED_COMMON_KEYS = listOf("sort", "status", "gender", "days")
internal const val CURATED_CATEGORY_THEME = "题材向"

internal data class CuratedChannelDef(
    val id: String,
    val label: String,
    val category: String,
    val clauses: List<Map<String, String>>,
)

/** 已按当前体裁的 landpage.options 解析成 option id 的栏目。 */
data class ResolvedChannel(
    val id: String,
    val label: String,
    val category: String,
    val queries: List<Map<String, String>>,
)

internal data class BrowseQuery(
    val genre: String,
    val selected: Map<String, String>,
)

private fun one(field: String, vararg values: String): List<Map<String, String>> =
    values.map { mapOf(field to it) }

private fun and(field1: String, value1: String, field2: String, vararg values: String): List<Map<String, String>> =
    values.map { mapOf(field1 to value1, field2 to it) }

private fun ch(
    id: String,
    label: String,
    category: String,
    clauses: List<Map<String, String>>,
) = CuratedChannelDef(id, label, category, clauses)

internal val CuratedChannelDefs: List<CuratedChannelDef> = listOf(
    // 题材向
    ch("fantasy", "玄幻奇幻", "题材向",
        one("theme", "玄幻", "奇幻", "魔幻") + one("background", "异界", "游戏世界")),
    ch("plot_twist", "反转", "题材向",
        one("theme", "剧情", "反转") + one("setting", "反套路主角")),
    ch("action_adventure", "动作冒险", "题材向",
        one("theme", "动作", "冒险") + one("setting", "拳击手")),
    ch("scifi_future", "科幻", "题材向",
        one("theme", "科幻") + one("background", "未来", "星际")),
    ch("romance", "爱情", "题材向",
        one("theme", "爱情") + one("setting", "痴情")),
    ch("family_baby", "家庭萌宝", "题材向",
        one("theme", "家庭", "家族", "萌宝") + one("setting", "团宠", "神童")),
    ch("costume_romance", "古装爱情", "题材向",
        and("theme", "爱情", "background", "古代", "架空", "多朝代")),
    ch("urban_career", "都市职业", "题材向",
        one("background", "职场", "商界") +
            and("setting", "医生", "background", "现代") +
            and("setting", "律师", "background", "现代") +
            and("setting", "商界精英", "background", "现代") +
            and("setting", "特工", "background", "现代")),
    ch("comedy", "喜剧", "题材向",
        one("theme", "喜剧") + one("setting", "戏精", "作精", "古灵精怪")),
    ch("pet", "宠物", "题材向", one("setting", "萌宠", "锦鲤")),
    ch("food", "美食", "题材向", one("setting", "厨师", "厨娘")),
    ch("war_disaster", "战争灾难", "题材向",
        one("theme", "战争", "灾难") + one("background", "乱世")),
    ch("zhiguai", "志怪", "题材向",
        one("theme", "志怪") + one("setting", "诡物", "神怪")),
    ch("thriller_horror", "惊悚恐怖", "题材向",
        one("theme", "惊悚", "恐怖") + one("setting", "变异体")),

    // 人设向
    ch("comeback", "逆袭", "人设向",
        one("setting", "小人物", "市井英雄", "逆境少年", "反套路主角", "灰姑娘", "落魄女主", "废柴") +
            one("theme", "成长")),
    ch("sweet_love", "甜宠", "人设向",
        one("setting", "甜妹", "宠妻", "宠夫", "欢喜冤家", "年龄差", "白月光")),
    ch("strong_male", "大男主", "人设向",
        one("setting", "大男主", "天之骄子", "热血硬汉", "无敌强者")),
    ch("strong_female", "大女主", "人设向",
        one("setting", "大女主", "商界女王", "直爽女主", "美强惨", "清冷女主")),
    ch("mystery_detective", "悬疑探案", "人设向",
        one("theme", "悬疑") + one("setting", "法医", "仵作", "律师", "毒士")),
    ch("gifted", "天赋异禀", "人设向",
        one("setting", "神女", "血脉错位", "天生灵骨", "银发", "天才", "神童")),
    ch("power_couple", "强强联合", "人设向",
        one("setting", "强强联合", "商界精英", "业界精英", "天才", "心思缜密", "杀伐果断")),
    ch("cold_contrast", "高冷反差", "人设向",
        one("setting", "高冷", "高冷克制", "外冷内热", "嘴硬心软", "反差萌", "反差强")),
    ch("big_shot", "大佬", "人设向",
        one("setting", "深藏不露", "传奇身份", "常胜", "无敌强者")),
    ch("costume_politics", "古装权谋", "人设向",
        one("setting", "女帝", "将军", "书生", "毒士")),
    ch("age_gap", "年龄差", "人设向",
        one("setting", "大叔", "年龄差", "年上", "年下")),
    ch("wuxia", "侠客江湖", "人设向",
        one("setting", "侠客", "剑客", "刺客杀手", "武林高手") + one("background", "江湖")),
    ch("slice_of_life", "生活", "人设向",
        one("setting", "亲缘纠葛", "包租公", "毒舌", "群像")),
    ch("fantasy_races", "异族幻想", "人设向",
        one("setting", "狼人", "异族", "骑士", "龙族", "变异体")),

    // 场景向
    ch("ancient_world", "古代", "场景向",
        one("theme", "古装") + one("background", "古代", "架空", "多朝代")),
    ch("modern_urban", "现代", "场景向",
        one("theme", "都市") + one("background", "现代", "职场", "商界", "世家")),
    ch("period_drama", "年代", "场景向", one("theme", "年代")),
    ch("youth_campus", "青春校园", "场景向",
        one("theme", "青春") + one("background", "校园") + one("setting", "校园焦点", "乖乖女", "不羁少年")),
    ch("wild_imagination", "脑洞", "场景向",
        one("background", "未来", "星际", "异界", "游戏世界") + one("theme", "科幻", "奇幻")),
    ch("countryside", "乡村", "场景向", one("background", "乡村")),
    ch("showbiz", "娱乐圈", "场景向",
        one("background", "星光") + one("theme", "综艺") + one("setting", "主播")),
    ch("republic_era", "民国", "场景向",
        one("background", "民国") + one("setting", "少帅", "年代枭雄")),
    ch("post_apocalyptic", "末世废土", "场景向",
        one("background", "废土", "极寒", "高温", "洪荒", "海洋")),
)

internal val OfficialFilterLabels: Map<String, List<String>> = mapOf(
    "theme" to listOf(
        "战争", "家庭", "剧情", "恐怖", "动作", "爱情", "悬疑", "成长", "传奇", "冒险",
        "魔幻", "家族", "萌宝", "志怪", "古装", "玄幻", "奇幻", "年代", "都市", "青春",
        "喜剧", "科幻", "灾难", "综艺", "反转", "惊悚",
    ),
    "setting" to listOf(
        "大女主", "团宠", "直爽女主", "大男主", "强强联合", "商界精英", "亲缘纠葛", "神女",
        "忠诚男主", "天之骄子", "热血硬汉", "群像", "大叔", "美强惨", "小人物", "反套路主角",
        "市井英雄", "商界女王", "常胜", "深藏不露", "传奇身份", "无敌强者", "业界精英", "医生",
        "法医", "律师", "特工", "黑客", "厨师", "厨娘", "拳击手", "主播", "落魄女主",
        "血脉错位", "侠客", "剑客", "刺客杀手", "武林高手", "少帅",
    ),
    "background" to listOf(
        "现代", "乡村", "民国", "方言", "游戏世界", "古代", "未来", "架空", "校园", "职场",
        "商界", "异界", "江湖", "世家", "星光", "星际", "荒岛",
    ),
)

private val FilterGroupOrder = listOf("theme", "setting", "background", "sort", "status", "gender", "days")

/**
 * 按宿主 mergeOptions 的规则整理展示用筛选项：
 * 主题/设定/背景只保留官方清单并按其顺序排列，其余组保留 Core 选项并补「全部」。
 */
internal fun alignFilterGroups(groups: List<FilterGroup>): List<FilterGroup> {
    val ordered = groups.withIndex().sortedWith(
        compareBy({ groupOrderIndex(it.value.key) }, { it.index }),
    ).map { it.value }
    return ordered.map { group ->
        if (group.key in CURATED_DETAIL_KEYS) {
            val byLabel = group.options.filter { it.id.isNotBlank() }.associateBy { it.label.trim() }
            val visible = buildList {
                add(FilterOption("", "全部"))
                (OfficialFilterLabels[group.key] ?: emptyList()).forEach { label ->
                    byLabel[label]?.let { add(FilterOption(it.id, it.label)) }
                }
            }
            group.copy(options = visible)
        } else {
            val normalized = group.options.map { option ->
                if (option.id.isBlank()) option.copy(label = "全部") else option
            }.distinctBy { it.label }
            val all = normalized.firstOrNull { it.id.isBlank() } ?: FilterOption("", "全部")
            group.copy(options = listOf(all) + normalized.filter { it.id.isNotBlank() })
        }
    }
}

private fun groupOrderIndex(key: String): Int = FilterGroupOrder.indexOf(key).let { if (it < 0) FilterGroupOrder.size else it }

/** 用原始（未裁剪）landpage.options 的标签→ID 映射解析当前体裁可用的精选题材栏目。 */
internal fun resolveCuratedChannels(groups: List<FilterGroup>): List<ResolvedChannel> {
    val maps = mutableMapOf<String, MutableMap<String, String>>()
    groups.forEach { group ->
        val byLabel = maps.getOrPut(group.key) { mutableMapOf() }
        group.options.forEach { option ->
            val id = option.id.trim()
            if (id.isNotBlank()) byLabel[option.label.trim()] = id
        }
    }
    return CuratedChannelDefs.mapNotNull { def ->
        val queries = def.clauses.mapNotNull { clause ->
            val query = LinkedHashMap<String, String>()
            var ok = true
            clause.forEach { (field, label) ->
                if (ok) {
                    val id = maps[field]?.get(label)
                    if (id.isNullOrBlank()) ok = false else query[field] = id
                }
            }
            if (ok && query.isNotEmpty()) query else null
        }.distinct()
        if (queries.isEmpty()) null else ResolvedChannel(def.id, def.label, def.category, queries)
    }
}

/** 当前选择对应的一个或多个 landpage.list 查询；精选题材栏目可能拆成多个条件。 */
internal fun buildBrowseQueries(selection: BrowseSelection, rawGroups: List<FilterGroup>): List<BrowseQuery> {
    if (selection.contentMode == BrowseContentMode.DETAILED) {
        return listOf(BrowseQuery(selection.genre, DiscoveryMapper.options(selection)))
    }
    val common = selection.options
        .filterKeys { it in CURATED_COMMON_KEYS }
        .filterValues { it.isNotBlank() }
    val resolved = selection.channel.takeIf { it.isNotBlank() }?.let { channelId ->
        resolveCuratedChannels(rawGroups).firstOrNull { it.id == channelId }
    }
    val queries = resolved?.queries?.map { it + common } ?: listOf(common)
    return queries.distinct().map { BrowseQuery(selection.genre, it) }
}

internal fun browseAppliedCount(selection: BrowseSelection): Int =
    selection.options.values.count { it.isNotBlank() } +
        if (selection.contentMode == BrowseContentMode.CURATED && selection.channel.isNotBlank()) 1 else 0

/** 手机快捷行：精选题材模式取前 8 个题材向栏目；若已选栏目不在其中则补进来。 */
internal fun curatedQuickChannels(channels: List<ResolvedChannel>, selectedId: String): List<ResolvedChannel> {
    val picks = channels.filter { it.category == CURATED_CATEGORY_THEME }.take(8).toMutableList()
    if (selectedId.isNotBlank() && picks.none { it.id == selectedId }) {
        channels.firstOrNull { it.id == selectedId }?.let { picks += it }
    }
    return picks
}
