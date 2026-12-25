package vn.canhan.xemtrenxe

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import coil.load

class VideoAdapter(private val onPlay: (Int) -> Unit) :
    ListAdapter<Video, VideoAdapter.Holder>(Diff) {

    class Holder(v: View) : RecyclerView.ViewHolder(v) {
        val thumb: ImageView = v.findViewById(R.id.thumb)
        val length: TextView = v.findViewById(R.id.length)
        val title: TextView = v.findViewById(R.id.title)
        val channel: TextView = v.findViewById(R.id.channel)
        val star: ImageButton = v.findViewById(R.id.star)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_video, parent, false)
        val holder = Holder(v)
        holder.itemView.setOnClickListener {
            val pos = holder.bindingAdapterPosition
            if (pos != RecyclerView.NO_POSITION) onPlay(pos)
        }
        holder.star.setOnClickListener {
            val pos = holder.bindingAdapterPosition
            if (pos != RecyclerView.NO_POSITION) {
                val item = getItem(pos)
                Library.toggleFavorite(item)
                holder.star.showFavorite(item.id)
            }
        }
        return holder
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val item = getItem(position)
        holder.thumb.load(item.thumb)
        holder.title.text = item.title
        holder.channel.text = item.channel
        holder.length.text = item.lengthText
        holder.length.visibility = if (item.live || item.seconds > 0L) View.VISIBLE else View.GONE
        holder.star.showFavorite(item.id)
    }

    private object Diff : DiffUtil.ItemCallback<Video>() {
        override fun areItemsTheSame(oldItem: Video, newItem: Video) = oldItem.id == newItem.id
        override fun areContentsTheSame(oldItem: Video, newItem: Video) = oldItem == newItem
    }
}

fun ImageButton.showFavorite(id: String?) {
    val fav = id != null && Library.isFavorite(id)
    setImageResource(if (fav) R.drawable.ic_star else R.drawable.ic_star_border)
    contentDescription = context.getString(if (fav) R.string.unfavorite else R.string.favorite)
}
