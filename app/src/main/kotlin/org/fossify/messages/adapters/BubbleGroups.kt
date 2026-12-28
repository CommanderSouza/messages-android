// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossify.messages.adapters

import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.view.View
import androidx.core.view.isInvisible
import androidx.recyclerview.widget.RecyclerView
import org.fossify.messages.databinding.ItemMessageBinding
import org.fossify.messages.models.Message
import org.fossify.messages.models.ThreadItem
import org.fossify.commons.R as CommonsR

/**
 * Draws the bubbles of a conversation. What one person writes in a row is one group, as the rows of
 * Escale's cards: 2 dp apart, `extraSmall` corners on the side they are on, `large` ones elsewhere,
 * and the picture of the person next to the last one. It is a decoration because a message that
 * comes or goes changes how its neighbours look.
 */
class BubbleGroups(private val list: RecyclerView, private val adapter: ThreadAdapter) : RecyclerView.ItemDecoration() {
    private val gap = list.resources.getDimensionPixelSize(CommonsR.dimen.medium_margin)
    private val outer = list.resources.getDimension(CommonsR.dimen.escale_corner_large)
    private val inner = list.resources.getDimension(CommonsR.dimen.escale_corner_extra_small)

    init {
        adapter.registerAdapterDataObserver(object : RecyclerView.AdapterDataObserver() {
            override fun onItemRangeInserted(positionStart: Int, itemCount: Int) = reshape()
            override fun onItemRangeRemoved(positionStart: Int, itemCount: Int) = reshape()
            override fun onItemRangeMoved(fromPosition: Int, toPosition: Int, itemCount: Int) = reshape()
        })
    }

    private fun reshape() {
        list.post { list.invalidateItemDecorations() }
    }

    override fun getItemOffsets(outRect: Rect, view: View, parent: RecyclerView, state: RecyclerView.State) {
        val position = parent.getChildAdapterPosition(view)
        val messages = adapter.currentList
        val message = messages.getOrNull(position) as? Message ?: return
        val follows = message.isGroupedWith(messages.getOrNull(position - 1))
        val goesOn = message.isGroupedWith(messages.getOrNull(position + 1))
        if (!follows) outRect.top = gap

        ItemMessageBinding.bind(view).apply {
            if (message.isReceivedMessage()) threadMessageSenderPhoto.isInvisible = goesOn
            val attached = message.attachment?.attachments?.isNotEmpty() == true
            threadMessageBody.background = bubble(
                received = message.isReceivedMessage(),
                joined = follows || attached,
                rtl = parent.layoutDirection == View.LAYOUT_DIRECTION_RTL,
            )
        }
    }

    private fun Message.isGroupedWith(other: ThreadItem?) =
        other is Message && other.isReceivedMessage() == isReceivedMessage() &&
            (!isReceivedMessage() || other.senderPhoneNumber == senderPhoneNumber)

    private fun bubble(received: Boolean, joined: Boolean, rtl: Boolean) = GradientDrawable().apply {
        val top = if (joined) inner else outer
        cornerRadii = if (received != rtl) {
            floatArrayOf(top, top, outer, outer, outer, outer, inner, inner)
        } else {
            floatArrayOf(outer, outer, top, top, inner, inner, outer, outer)
        }
        val color = if (received) CommonsR.color.escale_surface_bright else CommonsR.color.escale_primary
        setColor(list.context.getColor(color))
    }
}
