// Modified for MonetSU by MonetCarlos. See NOTICE.
package com.monetcarlos.monetsu.manager.shell

import android.os.Bundle
import android.provider.DocumentsContract
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.monetcarlos.monetsu.manager.*
import kotlinx.coroutines.*

class ShellTutorialActivity : ComponentActivity() {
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
                        while(it.moveToNext()) if(it.getString(0) in files) error("同名文件已存在，请选择空文件夹")
                    }
                    for(file in files) {
                        val doc = requireNotNull(DocumentsContract.createDocument(cr,dir,"application/octet-stream",file))
                        requireNotNull(cr.openOutputStream(doc)).use { out -> assets.open(file).use { it.copyTo(out) } }
                    }
                }.fold({"已导出两个文件"},{ if(it.message?.startsWith("同名文件")==true) it.message!! else "导出失败，请检查目标文件夹" })
            }
            Toast.makeText(this@ShellTutorialActivity,result,Toast.LENGTH_LONG).show()
        }
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(ComposeView(this).apply { setContent {
            Page("终端工具",::finish) {
                Block {
                    Column(Modifier.padding(18.dp),verticalArrangement=Arrangement.spacedBy(15.dp)) {
                        Label("1  将 rish 和 rish_monetsu.dex 导出到一个空文件夹。")
                        Label("2  用文本编辑器打开 rish，将 PKG 改为终端应用的包名，例如 com.termux。")
                        Label("3  将两个文件一起移到终端的私有目录。启动 MonetSU 后，在该目录执行以下命令。")
                        Label("sh rish",17,accent())
                        Action("导出文件",Modifier.fillMaxWidth(),true) { export.launch(null) }
                    }
                }
            }
        } })
    }
}
