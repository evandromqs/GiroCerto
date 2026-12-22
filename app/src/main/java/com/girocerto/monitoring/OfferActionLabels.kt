package com.girocerto.monitoring

/**
 * Which controls of a driver app may be tapped automatically. A whole label (or view id) must
 * name the action: words inside other text, such as terms or "fechar", never qualify.
 */
internal object OfferActionLabels {
    private const val OBJECT = "( (a |o )?(corrida|entrega|viagem|pedido|oferta|solicita[cç][aã]o))?"
    private const val SUFFIX = "([ •·:\\-]*(por )?(R\\$ ?[0-9][0-9.,]*|\\(?[0-9]+ ?s?\\)?))?"

    private val accept = Regex("^(toque para )?(aceitar|accept)$OBJECT$SUFFIX$", RegexOption.IGNORE_CASE)
    private val reject = Regex("^(recusar|rejeitar|descartar|decline|reject|n[aã]o quero)$OBJECT$SUFFIX$", RegexOption.IGNORE_CASE)
    private val acceptId = Regex("^(btn_|button_|action_)?(accept|aceitar|take)(_(button|btn|offer|trip|ride|order))?$")
    private val rejectId = Regex("^(btn_|button_|action_)?(reject|decline)(_(button|btn|offer|trip|ride|order))?$")

    fun isAccept(label: String?, viewId: String? = null) = matches(accept, acceptId, label, viewId)
    fun isReject(label: String?, viewId: String? = null) = matches(reject, rejectId, label, viewId)

    private fun matches(text: Regex, id: Regex, label: String?, viewId: String?) =
        label?.trim()?.let(text::matches) == true ||
            viewId?.substringAfterLast('/')?.lowercase()?.let(id::matches) == true
}
