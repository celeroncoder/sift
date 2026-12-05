package dev.khushal.sift.data

data class BodyRow(val id: Long, val body: String, val address: String)

data class SenderCount(val threadKey: String, val displayName: String, val count: Int, val tagId: Long?)

data class SenderTagCount(val threadKey: String, val tagId: Long, val count: Int)
