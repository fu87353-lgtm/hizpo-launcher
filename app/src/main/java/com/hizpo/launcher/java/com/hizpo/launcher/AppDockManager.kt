package com.hizpo.launcher

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.text.Collator
import java.util.Locale

data class DockItem(val key: String, val label: String)

/**
 * Dock'u (yatay liste) yönetir: varsayılanlar, kalıcı saklama, uygulama başlatma ve
 * "Uygulama Ekle" diyaloğu. Anahtar biçimi: "pkg:<paket>" veya "act:bluetooth" / "act:settings".
 */
class AppDockManager(private val activity: Activity) {

    private val pm: PackageManager = activity.packageManager
    private val prefs = activity.getSharedPreferences(LauncherPrefs.NAME, Context.MODE_PRIVATE)
    private val items = mutableListOf<DockItem>()
    private val dockAdapter = DockAdapter()
    private var dialog: Dialog? = null

    fun attach(list: RecyclerView) {
        list.layoutManager = LinearLayoutManager(activity, RecyclerView.HORIZONTAL, false)
        list.adapter = dockAdapter
        list.itemAnimator = null
        load()
        dockAdapter.notifyDataSetChanged()
    }

    // ---------------------------------------------------------------- saklama

    private fun load() {
        items.clear()
        val raw = prefs.getString(KEY_DOCK, null)
        if (raw == null) {
            items.addAll(defaults())
            save()
            return
        }
        for (line in raw.split("\n")) {
            if (line.isBlank()) continue
            val parts = line.split("\t", limit = 2)
            val item = DockItem(parts[0], parts.getOrElse(1) { parts[0] })
            if (isAvailable(item.key)) items.add(item)
        }
    }

    private fun save() {
        prefs.edit().putString(KEY_DOCK, items.joinToString("\n") { "${it.key}\t${it.label}" }).apply()
    }

    private fun isAvailable(key: String): Boolean = when {
        key.startsWith(PKG) -> pm.getLaunchIntentForPackage(key.removePrefix(PKG)) != null
        else -> key == KEY_BT || key == KEY_SETTINGS
    }

    private fun defaults(): List<DockItem> {
        val out = mutableListOf<DockItem>()
        fun firstInstalled(label: String, pkgs: List<String>) {
            pkgs.firstOrNull { pm.getLaunchIntentForPackage(it) != null }
                ?.let { out.add(DockItem(PKG + it, label)) }
        }
        firstInstalled(
            activity.getString(R.string.dock_navigation),
            listOf(
                "com.google.android.apps.maps", "com.waze", "ru.yandex.yandexnavi",
                "com.here.app.maps", "net.osmand", "net.osmand.plus", "com.sygic.aura"
            )
        )
        firstInstalled(
            activity.getString(R.string.dock_radio),
            listOf("com.android.fmradio", "com.mediatek.fmradio", "com.sec.android.app.fm", "com.caf.fmradio")
        )
        firstInstalled(
            activity.getString(R.string.dock_music),
            listOf(
                "com.spotify.music", "com.google.android.apps.youtube.music", "com.google.android.music",
                "com.sec.android.app.music", "com.android.music", "deezer.android.app"
            )
        )
        out.add(DockItem(KEY_BT, activity.getString(R.string.dock_bluetooth)))
        out.add(DockItem(KEY_SETTINGS, activity.getString(R.string.dock_settings)))
        firstInstalled(activity.getString(R.string.dock_youtube), listOf("com.google.android.youtube"))
        return out
    }

    // ------------------------------------------------------------- başlatma / ikon

    private fun launch(item: DockItem) {
        val intent: Intent? = when {
            item.key == KEY_BT -> Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
            item.key == KEY_SETTINGS -> Intent(Settings.ACTION_SETTINGS)
            item.key.startsWith(PKG) -> pm.getLaunchIntentForPackage(item.key.removePrefix(PKG))
            else -> null
        }
        if (intent == null) {
            toast(activity.getString(R.string.open_failed))
            return
        }
        try {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            activity.startActivity(intent)
        } catch (e: Exception) {
            toast(activity.getString(R.string.open_failed))
        }
    }

    private fun iconFor(key: String): Drawable? = when {
        key == KEY_BT -> ContextCompat.getDrawable(activity, R.drawable.ic_bluetooth)
        key == KEY_SETTINGS -> ContextCompat.getDrawable(activity, R.drawable.ic_settings)
        key.startsWith(PKG) -> try {
            pm.getApplicationIcon(key.removePrefix(PKG))
        } catch (e: PackageManager.NameNotFoundException) {
            null
        }
        else -> null
    }

    private fun toast(msg: String) = Toast.makeText(activity, msg, Toast.LENGTH_SHORT).show()

    // -------------------------------------------------------------- dock listesi

    private inner class DockAdapter : RecyclerView.Adapter<DockAdapter.VH>() {
        inner class VH(v: View) : RecyclerView.ViewHolder(v) {
            val icon: ImageView = v.findViewById(R.id.ivIcon)
            val label: TextView = v.findViewById(R.id.tvLabel)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            VH(LayoutInflater.from(parent.context).inflate(R.layout.item_dock_app, parent, false))

        override fun getItemCount() = items.size

        override fun onBindViewHolder(holder: VH, position: Int) {
            val item = items[position]
            holder.label.text = item.label
            holder.icon.setImageDrawable(iconFor(item.key))
            holder.itemView.setOnClickListener {
                val pos = holder.bindingAdapterPosition
                if (pos != RecyclerView.NO_POSITION) launch(items[pos])
            }
            holder.itemView.setOnLongClickListener {
                val pos = holder.bindingAdapterPosition
                if (pos != RecyclerView.NO_POSITION) {
                    val removed = items.removeAt(pos)
                    notifyItemRemoved(pos)
                    save()
                    toast(activity.getString(R.string.removed_from_dock, removed.label))
                }
                true
            }
        }
    }

    // ----------------------------------------------------------- uygulama seçici

    private data class PickEntry(val key: String, val label: String)

    private fun pickEntries(): List<PickEntry> {
        val collator = Collator.getInstance(Locale("tr", "TR"))
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(launcherIntent, 0)
            .filter { it.activityInfo.packageName != activity.packageName }
            .distinctBy { it.activityInfo.packageName }
            .map { PickEntry(PKG + it.activityInfo.packageName, it.loadLabel(pm).toString().replace("\t", " ").replace("\n", " ")) }
            .sortedWith { a, b -> collator.compare(a.label, b.label) }
        return listOf(
            PickEntry(KEY_BT, activity.getString(R.string.dock_bluetooth)),
            PickEntry(KEY_SETTINGS, activity.getString(R.string.dock_settings))
        ) + apps
    }

    private fun toggle(entry: PickEntry) {
        val index = items.indexOfFirst { it.key == entry.key }
        if (index >= 0) {
            items.removeAt(index)
            dockAdapter.notifyItemRemoved(index)
        } else {
            items.add(DockItem(entry.key, entry.label))
            dockAdapter.notifyItemInserted(items.size - 1)
        }
        save()
    }

    private inner class PickerAdapter(private val entries: List<PickEntry>) :
        RecyclerView.Adapter<PickerAdapter.VH>() {

        inner class VH(v: View) : RecyclerView.ViewHolder(v) {
            val icon: ImageView = v.findViewById(R.id.ivIcon)
            val label: TextView = v.findViewById(R.id.tvLabel)
            val check: ImageView = v.findViewById(R.id.ivCheck)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            VH(LayoutInflater.from(parent.context).inflate(R.layout.item_app_icon, parent, false))

        override fun getItemCount() = entries.size

        override fun onBindViewHolder(holder: VH, position: Int) {
            val e = entries[position]
            holder.label.text = e.label
            holder.icon.setImageDrawable(iconFor(e.key))
            holder.check.visibility = if (items.any { it.key == e.key }) View.VISIBLE else View.GONE
            holder.itemView.setOnClickListener {
                val pos = holder.bindingAdapterPosition
                if (pos != RecyclerView.NO_POSITION) {
                    toggle(entries[pos])
                    notifyItemChanged(pos)
                }
            }
        }
    }

    fun showPicker() {
        dismissDialog()
        val view = LayoutInflater.from(activity).inflate(R.layout.dialog_app_picker, null)
        val list = view.findViewById<RecyclerView>(R.id.pickerList)
        list.layoutManager = GridLayoutManager(activity, 5)
        list.adapter = PickerAdapter(pickEntries())

        val d = Dialog(activity)
        d.requestWindowFeature(Window.FEATURE_NO_TITLE)
        d.setContentView(view)
        d.window?.setBackgroundDrawableResource(R.drawable.bg_dialog)
        view.findViewById<View>(R.id.btnDone).setOnClickListener { d.dismiss() }
        d.setOnDismissListener { if (dialog === d) dialog = null }
        d.show()
        val dm = activity.resources.displayMetrics
        d.window?.setLayout((dm.widthPixels * 0.72f).toInt(), (dm.heightPixels * 0.84f).toInt())
        dialog = d
    }

    /** Activity yok edilirken pencere sızıntısını önler. */
    fun dismissDialog() {
        dialog?.dismiss()
        dialog = null
    }

    companion object {
        private const val KEY_DOCK = "dock_items"
        private const val PKG = "pkg:"
        private const val KEY_BT = "act:bluetooth"
        private const val KEY_SETTINGS = "act:settings"
    }
}
