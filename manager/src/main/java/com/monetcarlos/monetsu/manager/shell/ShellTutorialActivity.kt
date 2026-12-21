// Modified for MonetSU by MonetCarlos. See NOTICE.
package com.monetcarlos.monetsu.manager.shell

import android.os.Bundle
import android.provider.DocumentsContract
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.monetcarlos.monetsu.manager.R
import com.monetcarlos.monetsu.manager.*
import kotlinx.coroutines.*

class ShellTutorialActivity : LocalizedActivity() {
    private class ExistingExportFile : IllegalStateException()

    private val export = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        if(tree==null) return@registerForActivityResult
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val dir = DocumentsContract.buildDocumentUriUsingTree(tree,DocumentsContract.getTreeDocumentId(tree))
                    val cr = contentResolver
                    val files = listOf("rish","rish_monetsu.dex")
                    val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree,DocumentsContract.getTreeDocumentId(tree))
                    requireNotNull(cr.query(children,arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),null,null,null)).use {
                        while(it.moveToNext()) if(it.getString(0) in files) throw ExistingExportFile()
                    }
                    for(file in files) {
                        val doc = requireNotNull(DocumentsContract.createDocument(cr,dir,"application/octet-stream",file))
                        requireNotNull(cr.openOutputStream(doc)).use { out -> assets.open(file).use { it.copyTo(out) } }
                    }
                }.fold(
                    onSuccess = { R.string.ms_export_done },
                    onFailure = {
                        if (it is ExistingExportFile) R.string.ms_export_exists else R.string.ms_export_failed
                    }
                )
            }
            Toast.makeText(this@ShellTutorialActivity,result,Toast.LENGTH_LONG).show()
        }
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(ComposeView(this).apply { setContent {
            Page(stringResource(R.string.ms_terminal),::finish) {
                Block {
                    Column(Modifier.padding(18.dp),verticalArrangement=Arrangement.spacedBy(15.dp)) {
                        Label(stringResource(R.string.ms_terminal_step_export))
                        Label(stringResource(R.string.ms_terminal_step_package))
                        Label(stringResource(R.string.ms_terminal_step_run))
                        Label("sh rish",17,accent())
                        Action(stringResource(R.string.ms_export_files),Modifier.fillMaxWidth(),true) { export.launch(null) }
                    }
                }
            }
        } })
    }
}
