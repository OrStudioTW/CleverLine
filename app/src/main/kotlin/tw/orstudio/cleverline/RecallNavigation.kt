package tw.orstudio.cleverline

import java.lang.reflect.Modifier

internal class RecallNavigation private constructor(
    val chatId: String,
    private val group: Boolean,
    private val requestType: Class<*>,
) {
    fun request(localId: Long): Any {
        require(localId > 0)
        val constructor = requestType.constructors.single { candidate ->
            val types = candidate.parameterTypes
            types.size == 3 && types[0] == String::class.java && types[1] == Boolean::class.javaPrimitiveType &&
                types[2].constructors.any { it.parameterTypes.contentEquals(moveShape) }
        }
        val moveType = constructor.parameterTypes[2]
        val move = moveType.getConstructor(*moveShape).newInstance(null, localId, null)
        val result = constructor.newInstance(chatId, group, move)
        check(from(result)?.chatId == chatId)
        check(requestType.getMethod("getHighlightAndMove").invoke(result) === move)
        return result
    }

    companion object {
        const val EXTRA = "chatHistoryRequest"
        private val moveShape = arrayOf(List::class.java, Long::class.javaObjectType, List::class.java)

        fun match(chatId: String, key: String, candidates: Sequence<Pair<Long, String>>): Long? {
            if (!ChatPrivacySettings.isSupportedChatId(chatId)) return null
            return candidates.filter { (_, server) -> PrivacyKeys.hash("$chatId\n$server") == key }
                .singleOrNull()?.first?.takeIf { it > 0 }
        }

        fun from(value: Any?): RecallNavigation? {
            value ?: return null
            val type = value.javaClass
            val chat = type.getMethod("getChatId")
            val group = type.getMethod("isGroup")
            if (Modifier.isStatic(chat.modifiers) || Modifier.isStatic(group.modifiers) ||
                chat.returnType != String::class.java || group.returnType != Boolean::class.javaPrimitiveType
            ) return null
            val id = chat.invoke(value) as? String ?: return null
            if (!ChatPrivacySettings.isSupportedChatId(id)) return null
            return RecallNavigation(id, group.invoke(value) as Boolean, type)
        }
    }
}
