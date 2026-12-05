package com.example.statussaver

import android.content.ContentValues
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.documentfile.provider.DocumentFile
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

class MainActivity : AppCompatActivity() {

    private lateinit var tvInfo: TextView
    private lateinit var recyclerView: RecyclerView
    private val statusFiles = mutableListOf<DocumentFile>()
    private lateinit var adapter: StatusAdapter

    private val folderPicker =
        registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            if (uri != null) {
                contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
                getSharedPreferences("prefs", MODE_PRIVATE)
                    .edit()
                    .putString("status_tree_uri", uri.toString())
                    .apply()
                loadStatuses(uri)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tvInfo = findViewById(R.id.tvInfo)
        recyclerView = findViewById(R.id.recyclerView)
        recyclerView.layoutManager = LinearLayoutManager(this)
        adapter = StatusAdapter(statusFiles) { file -> saveToGallery(file) }
        recyclerView.adapter = adapter

        findViewById<Button>(R.id.btnSelectFolder).setOnClickListener {
            openWhatsAppStatusFolder()
        }

        val savedUri = getSharedPreferences("prefs", MODE_PRIVATE)
            .getString("status_tree_uri", null)
        if (savedUri != null) {
            loadStatuses(Uri.parse(savedUri))
        }
    }

    private fun openWhatsAppStatusFolder() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val initialUri = DocumentsContract.buildDocumentUri(
                "com.android.externalstorage.documents",
                "primary:Android/media/com.whatsapp/WhatsApp/Media/.Statuses"
            )
            intent.putExtra(DocumentsContract.EXTRA_INITIAL_URI, initialUri)
        }
        folderPicker.launch(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                DocumentsContract.buildDocumentUri(
                    "com.android.externalstorage.documents",
                    "primary:Android/media/com.whatsapp/WhatsApp/Media/.Statuses"
                )
            } else null
        )
    }

    private fun loadStatuses(treeUri: Uri) {
        statusFiles.clear()
        val dir = DocumentFile.fromTreeUri(this, treeUri)
        val files = dir?.listFiles()?.filter { file ->
            val name = file.name?.lowercase() ?: ""
            file.isFile && (name.endsWith(".jpg") || name.endsWith(".jpeg") || name.endsWith(".png") || name.endsWith(".mp4"))
        }?.sortedByDescending { it.lastModified() } ?: emptyList()

        statusFiles.addAll(files)
        adapter.notifyDataSetChanged()
        tvInfo.text = "Found ${statusFiles.size} status file(s)"
    }

    private fun saveToGallery(file: DocumentFile) {
        val name = file.name ?: "status_${System.currentTimeMillis()}"
        val isVideo = name.lowercase().endsWith(".mp4")
        val mime = if (isVideo) "video/mp4" else "image/jpeg"
        val collection = if (isVideo) {
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        } else {
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        }

        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val folder = if (isVideo) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES
                put(MediaStore.MediaColumns.RELATIVE_PATH, "$folder/StatusSaver")
            }
        }

        val destUri = contentResolver.insert(collection, values)
        if (destUri == null) {
            Toast.makeText(this, "Failed to create output file", Toast.LENGTH_SHORT).show()
            return
        }

        try {
            contentResolver.openInputStream(file.uri)?.use { input ->
                contentResolver.openOutputStream(destUri)?.use { output ->
                    input.copyTo(output)
                }
            }
            Toast.makeText(this, "Saved $name", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Error: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    class StatusAdapter(
        private val items: List<DocumentFile>,
        private val onSave: (DocumentFile) -> Unit
    ) : RecyclerView.Adapter<StatusAdapter.VH>() {

        class VH(view: View) : RecyclerView.ViewHolder(view) {
            val tvName: TextView = view.findViewById(R.id.tvFileName)
            val tvType: TextView = view.findViewById(R.id.tvFileType)
            val btnSave: Button = view.findViewById(R.id.btnSave)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_status, parent, false)
            return VH(v)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val item = items[position]
            val name = item.name ?: "Unknown"
            holder.tvName.text = name
            holder.tvType.text = if (name.lowercase().endsWith(".mp4")) "VIDEO" else "IMAGE"
            holder.btnSave.setOnClickListener { onSave(item) }
        }

        override fun getItemCount(): Int = items.size
    }
}
