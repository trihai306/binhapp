package com.tencongty.autobottiktok.workflows.Tiktok

import org.json.JSONArray

object WorkflowConfigFactory {
    fun videoInteractionFromParameters(parameters: Map<String, Any?>, bearerToken: String?): VideoInteractionConfig {
        fun parseBoolean(key: String, defaultValue: Boolean = false): Boolean {
            val value = parameters[key]
            return when (value) {
                is Boolean -> value
                is String -> value.toBoolean()
                is Number -> value.toInt() != 0
                else -> defaultValue
            }
        }

        fun parseNumber(key: String, defaultValue: Int = 0): Int {
            val value = parameters[key]
            return when (value) {
                is Number -> value.toInt()
                is String -> value.toIntOrNull() ?: defaultValue
                else -> defaultValue
            }
        }

        fun parseFloat(key: String, defaultValue: Float = 0f): Float {
            val value = parameters[key]
            return when (value) {
                is Number -> value.toFloat()
                is String -> value.toFloatOrNull() ?: defaultValue
                else -> defaultValue
            }
        }

        val name = parameters["name"] as? String ?: "Tương tác video ngẫu nhiên"
        val suggestionType = parameters["suggestion_type"] as? String ?: "suggest"
        val limitMode = parameters["limit_mode"] as? String ?: "video"
        val limitTimeFrom = parseNumber("limit_time_from")
        val limitTimeTo = parseNumber("limit_time_to")

        val minVideoIndex = parseNumber("limit_video_from", 1)
        val maxVideoIndex = parseNumber("limit_video_to", 5)
        val minWatchTime = parseNumber("view_from", 3)
        val maxWatchTime = parseNumber("view_to", 10)

        val likeEnabled = parseBoolean("enable_emotion", false)
        val followEnabled = parseBoolean("enable_follow", false)
        val favoriteEnabled = parseBoolean("enable_favorite", false)
        val repostEnabled = parseBoolean("enable_repost", false)
        val commentEnabled = parseBoolean("enable_comment", false)

        val likeProbability = parseFloat("emotion_rate", 100f) / 100f
        val likeDelayMin = parseNumber("emotion_gap_from", 1)
        val likeDelayMax = parseNumber("emotion_gap_to", 3)

        val followProbability = parseFloat("follow_rate", 100f) / 100f
        val followDelayMin = parseNumber("follow_gap_from", 1)
        val followDelayMax = parseNumber("follow_gap_to", 3)

        val favoriteProbability = parseFloat("favorite_rate", 100f) / 100f
        val favoriteDelayMin = parseNumber("favorite_gap_from", 1)
        val favoriteDelayMax = parseNumber("favorite_gap_to", 3)

        val repostProbability = parseFloat("repost_rate", 100f) / 100f
        val repostDelayMin = parseNumber("repost_gap_from", 1)
        val repostDelayMax = parseNumber("repost_gap_to", 3)

        val commentProbability = parseFloat("comment_rate", 100f) / 100f
        val commentDelayMin = parseNumber("comment_gap_from", 1)
        val commentDelayMax = parseNumber("comment_gap_to", 3)

        val commentContent = when (val cc = parameters["comment_contents"]) {
            is List<*> -> cc.mapNotNull { it as? String }
            is JSONArray -> {
                val list = mutableListOf<String>()
                for (i in 0 until cc.length()) list.add(cc.getString(i))
                list
            }
            else -> emptyList()
        }

        val deleteCommentAfterDone = parseBoolean("delete_comment_after_done", false)
        val contentGroupId = parseNumber("content_group_id", 1)

        return VideoInteractionConfig(
            name = name,
            suggestionType = suggestionType,
            limitMode = limitMode,
            limitTimeFrom = if (limitTimeFrom > 0) limitTimeFrom else null,
            limitTimeTo = if (limitTimeTo > 0) limitTimeTo else null,

            minVideoIndex = minVideoIndex,
            maxVideoIndex = maxVideoIndex,
            minWatchTime = minWatchTime,
            maxWatchTime = maxWatchTime,

            likeEnabled = likeEnabled,
            likeProbability = likeProbability,
            likeDelayMin = likeDelayMin,
            likeDelayMax = likeDelayMax,

            favoriteEnabled = favoriteEnabled,
            favoriteProbability = favoriteProbability,
            favoriteDelayMin = favoriteDelayMin,
            favoriteDelayMax = favoriteDelayMax,

            commentEnabled = commentEnabled,
            commentProbability = commentProbability,
            commentDelayMin = commentDelayMin,
            commentDelayMax = commentDelayMax,

            commentContent = commentContent,
            commentTag = null,
            commentTagEnabled = false,
            commentPlaceholder = "Thêm bình luận...",
            deleteCommentAfterDone = deleteCommentAfterDone,
            contentGroupId = contentGroupId,
            bearerToken = bearerToken,

            userList = (parameters["user_list"] as? List<*>)?.mapNotNull { it as? String }
        )
    }

    fun videoKeywordFromJson(parameters: Map<String, Any?>, bearerToken: String?): VideoKeywordInteractionConfig {
        fun n(key: String, defaultValue: Int = 0) = (parameters[key] as? Number)?.toInt() ?: defaultValue
        fun b(key: String, defaultValue: Boolean = false) = parameters[key] as? Boolean ?: defaultValue
        fun s(key: String, defaultValue: String = "") = parameters[key] as? String ?: defaultValue
        val danhSachTuKhoa: List<String> = when (val v = parameters["keyword_list"]) {
            is List<*> -> v.mapNotNull { it?.toString()?.trim() }.filter { it.isNotEmpty() }
            is String -> v.lines().map { it.trim() }.filter { it.isNotEmpty() }
            else -> emptyList()
        }
        val commentContents: List<String> = when (val v = parameters["comment_contents"]) {
            is List<*> -> v.map { it.toString() }
            is JSONArray -> (0 until v.length()).map { v.getString(it) }
            else -> emptyList()
        }
        return VideoKeywordInteractionConfig(
            isEnabled = true,
            actionName = s("name", "Keyword Video Interaction"),
            limitMode = s("limit_mode", "video"),
            maxVideosPerKeyword = n("limit_video_to", 5),
            keywordList = danhSachTuKhoa,
            minVideoIndex = n("limit_video_from", 1),
            minWatchTime = n("view_from", 3),
            maxWatchTime = n("view_to", 5),
            maxInteractionTime = n("limit_time_to", 300),
            likeEnabled = b("enable_emotion"),
            likeProbability = (n("emotion_rate", 0) / 100f),
            likeDelayMin = n("emotion_gap_from", 1),
            likeDelayMax = n("emotion_gap_to", 3),
            favoriteEnabled = b("enable_favorite"),
            favoriteProbability = (n("favorite_rate", 0) / 100f),
            favoriteDelayMin = n("favorite_gap_from", 1),
            favoriteDelayMax = n("favorite_gap_to", 3),
            commentEnabled = b("enable_comment"),
            commentProbability = (n("comment_rate", 0) / 100f),
            commentDelayMin = n("comment_gap_from", 1),
            commentDelayMax = n("comment_gap_to", 3),
            commentContent = commentContents,
            commentTag = if (b("comment_tag")) parameters["comment_tag_value"] as? String else null,
            commentTagEnabled = b("comment_tag"),
            deleteCommentAfterDone = b("delete_comment_after_done"),
            contentGroupId = n("content_group_id", 1),
            bearerToken = bearerToken
        )
    }

    fun videoUserFromJson(parameters: Map<String, Any?>, bearerToken: String?): VideoUserInteractionConfig {
        fun n(key: String, def: Int = 0) = (parameters[key] as? Number)?.toInt() ?: def
        fun b(key: String, def: Boolean = false) = parameters[key] as? Boolean ?: def
        fun s(key: String, def: String = "") = parameters[key] as? String ?: def

        val danhSachUser: List<String> = when (val v = parameters["user_list"] ?: parameters["link_list"]) {
            is List<*> -> v.mapNotNull { it?.toString()?.trim() }.filter { it.isNotEmpty() }
            is String -> v.lines().map { it.trim() }.filter { it.isNotEmpty() }
            else -> emptyList()
        }
        val commentContents: List<String> = when (val v = parameters["comment_contents"]) {
            is List<*> -> v.map { it.toString() }
            is JSONArray -> (0 until v.length()).map { v.getString(it) }
            else -> emptyList()
        }
        return VideoUserInteractionConfig(
            isEnabled = true,
            tenHanhDong = s("name", "Tương tác video theo User"),
            danhSachUser = danhSachUser,
            minVideoLimit = n("limit_video_from", 1),
            maxVideoLimit = n("limit_video_to", 2),
            maxInteractionTime = n("limit_time_to", 300),
            minWatchTime = n("view_from", 3),
            maxWatchTime = n("view_to", 5),
            likeEnabled = b("enable_emotion"),
            likeProbability = (n("emotion_rate", 0) / 100f),
            likeDelayMin = n("emotion_gap_from", 1),
            likeDelayMax = n("emotion_gap_to", 3),
            followEnabled = b("enable_follow"),
            followProbability = (n("follow_rate", 0) / 100f),
            followDelayMin = n("follow_gap_from", 1),
            followDelayMax = n("follow_gap_to", 3),
            favoriteEnabled = b("enable_favorite"),
            favoriteProbability = (n("favorite_rate", 0) / 100f),
            favoriteDelayMin = n("favorite_gap_from", 1),
            favoriteDelayMax = n("favorite_gap_to", 3),
            repostEnabled = b("enable_repost"),
            repostProbability = (n("repost_rate", 0) / 100f),
            repostDelayMin = n("repost_gap_from", 1),
            repostDelayMax = n("repost_gap_to", 3),
            commentEnabled = b("enable_comment"),
            commentProbability = (n("comment_rate", 0) / 100f),
            commentDelayMin = n("comment_gap_from", 1),
            commentDelayMax = n("comment_gap_to", 3),
            commentTag = parameters["comment_tag_value"] as? String,
            commentContent = commentContents,
            deleteCommentAfterDone = b("delete_comment_after_done"),
            contentGroupId = n("content_group_id", 1),
            bearerToken = bearerToken
        )
    }

    fun friendInteractionFromMap(parameters: Map<String, Any?>, bearerToken: String?): VideoFriendInteractionConfig {
        fun n(key: String, def: Int = 0) = (parameters[key] as? Number)?.toInt() ?: def
        fun b(key: String, def: Boolean = false) = parameters[key] as? Boolean ?: def
        fun s(key: String, def: String = "") = parameters[key] as? String ?: def
        val comments: List<String> = when (val v = parameters["comment_contents"]) {
            is List<*> -> v.map { it.toString() }
            is JSONArray -> (0 until v.length()).map { v.getString(it) }
            else -> emptyList()
        }
        val userList: List<String> = when (val v = parameters["user_list"]) {
            is List<*> -> v.map { it.toString() }
            is String -> v.lines().map { it.trim() }.filter { it.isNotEmpty() }
            else -> emptyList()
        }
        return VideoFriendInteractionConfig(
            name = parameters["name"] as? String,
            suggestionType = s("suggestion_type", "following"),
            limitMode = s("limit_mode", "video"),
            limitTimeFrom = (parameters["limit_time_from"] as? Number)?.toInt(),
            limitTimeTo = (parameters["limit_time_to"] as? Number)?.toInt(),
            targetVideoId = null,
            minVideoIndex = n("limit_user_from", 0),
            maxVideoIndex = n("limit_user_to", 0),
            minWatchTime = n("view_from", 0),
            maxWatchTime = n("view_to", 0),
            likeEnabled = b("enable_emotion"),
            likeProbability = (n("emotion_rate", 0) / 100f),
            likeDelayMin = n("emotion_gap_from", 0),
            likeDelayMax = n("emotion_gap_to", 0),
            followEnabled = b("enable_follow"),
            followProbability = (n("follow_rate", 0) / 100f),
            followDelayMin = n("follow_gap_from", 0),
            followDelayMax = n("follow_gap_to", 0),
            favoriteEnabled = b("enable_favorite"),
            favoriteProbability = (n("favorite_rate", 0) / 100f),
            favoriteDelayMin = n("favorite_gap_from", 0),
            favoriteDelayMax = n("favorite_gap_to", 0),
            repostEnabled = b("enable_repost"),
            repostProbability = (n("repost_rate", 0) / 100f),
            repostDelayMin = n("repost_gap_from", 0),
            repostDelayMax = n("repost_gap_to", 0),
            commentEnabled = b("enable_comment"),
            commentProbability = (n("comment_rate", 0) / 100f),
            commentDelayMin = n("comment_gap_from", 0),
            commentDelayMax = n("comment_gap_to", 0),
            commentContent = comments,
            commentTag = parameters["comment_tag_value"] as? String,
            deleteCommentAfterDone = b("delete_comment_after_done"),
            contentGroupId = n("content_group_id", 1),
            bearerToken = bearerToken,
            userList = if (userList.isNotEmpty()) userList else null
        )
    }

    fun videoTargetFromJson(parameters: Map<String, Any?>, bearerToken: String?): VideoTargetInteractionConfig {
        fun n(key: String, def: Int = 0) = (parameters[key] as? Number)?.toInt() ?: def
        fun b(key: String, def: Boolean = false) = parameters[key] as? Boolean ?: def
        fun fRate(key: String, def: Float = 0f) = ((parameters[key] as? Number)?.toFloat() ?: def) / 100f
        fun s(key: String, def: String? = null) = parameters[key] as? String ?: def

        val links: List<String> = when (val v = parameters["link_list"]) {
            is List<*> -> v.map { it.toString() }
            is String -> v.split("\n", " ", "\t").map { it.trim() }.filter { it.isNotEmpty() }
            else -> emptyList()
        }
        val comments: List<String> = when (val v = parameters["comment_contents"]) {
            is List<*> -> v.map { it.toString() }
            is JSONArray -> (0 until v.length()).map { v.getString(it) }
            else -> emptyList()
        }
        return VideoTargetInteractionConfig(
            name = s("name", "" ) ?: "",
            linkList = links,
            limitVideoFrom = n("limit_video_from", 1),
            limitVideoTo = n("limit_video_to", links.size),
            viewFrom = n("view_from", 0),
            viewTo = n("view_to", 0),
            enableFollow = b("enable_follow"),
            followRate = fRate("follow_rate", 0f),
            followGapFrom = n("follow_gap_from", 0),
            followGapTo = n("follow_gap_to", 0),
            enableFavorite = b("enable_favorite"),
            favoriteRate = fRate("favorite_rate", 0f),
            favoriteGapFrom = n("favorite_gap_from", 0),
            favoriteGapTo = n("favorite_gap_to", 0),
            enableRepost = b("enable_repost"),
            repostRate = fRate("repost_rate", 0f),
            repostGapFrom = n("repost_gap_from", 0),
            repostGapTo = n("repost_gap_to", 0),
            enableEmotion = b("enable_emotion"),
            emotionRate = fRate("emotion_rate", 0f),
            emotionGapFrom = n("emotion_gap_from", 0),
            emotionGapTo = n("emotion_gap_to", 0),
            enableComment = b("enable_comment"),
            commentRate = fRate("comment_rate", 0f),
            commentGapFrom = n("comment_gap_from", 0),
            commentGapTo = n("comment_gap_to", 0),
            commentTag = b("comment_tag"),
            commentTagValue = s("comment_tag_value", null),
            commentContents = comments,
            commentPlaceholder = s("comment_placeholder", null),
            deleteCommentAfterDone = b("delete_comment_after_done"),
            contentGroupId = n("content_group_id", 1),
            bearerToken = bearerToken
        )
    }
}


