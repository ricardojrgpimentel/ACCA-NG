package mattecarra.accapp.adapters

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import mattecarra.accapp.R

class LogRecyclerViewAdapter(private val listener: (String) -> Unit) : RecyclerView.Adapter<LogRecyclerViewAdapter.LogViewHolder>()
{
    private val lines = ArrayList<String>()
    // Lines received while paused. RecyclerView must be told about every change
    // to the list it shows, so they stay out of it until the user resumes.
    private val pending = ArrayDeque<String>()

    /** Only the end of the log: a saved state above 1 MB crashes the app. */
    fun saveState(bundle: Bundle)
    {
        bundle.putStringArrayList("lines", ArrayList((lines + pending).takeLast(SAVED_LINES)))
    }

    fun restoreState(bundle: Bundle)
    {
        bundle.getStringArrayList("lines")?.let { lines.addAll(it) }
    }

    fun add(line: String, show: Boolean = true)
    {
        if (!show) {
            pending.addLast(line)
            if (pending.size > MAX_LINES) pending.removeFirst()
            return
        }
        lines.add(line)
        notifyItemInserted(lines.size - 1)
        trim()
    }

    fun showPending()
    {
        if (pending.isEmpty()) return
        val start = lines.size
        lines.addAll(pending)
        notifyItemRangeInserted(start, pending.size)
        pending.clear()
        trim()
    }

    private fun trim()
    {
        val excess = lines.size - MAX_LINES
        if (excess <= 0) return
        lines.subList(0, excess).clear()
        notifyItemRangeRemoved(0, excess)
    }

    fun clearAll()
    {
        val count = lines.size
        lines.clear()
        pending.clear()
        notifyItemRangeRemoved(0, count)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): LogRecyclerViewAdapter.LogViewHolder
    {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.log_row, parent, false)
        return LogViewHolder(view)
    }

    override fun onBindViewHolder(holder: LogRecyclerViewAdapter.LogViewHolder, position: Int)
    {
        holder.bind(lines[position], listener)
    }

    override fun getItemCount(): Int
    {
        return lines.size
    }

    inner class LogViewHolder(internal var view: View) : RecyclerView.ViewHolder(view)
    {
        fun bind(line: String, listener: (String) -> Unit) = with(itemView) {
            view.findViewById<TextView>(R.id.line_text_view).text = line
            setOnClickListener { listener(line) }
        }
    }

    private companion object
    {
        const val MAX_LINES = 2000
        const val SAVED_LINES = 200
    }
}
