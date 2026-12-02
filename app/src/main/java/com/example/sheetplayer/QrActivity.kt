package com.example.sheetplayer

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter

class QrActivity : AppCompatActivity() {

    private var server: LinkServer? = null
    private fun dp(v: Int) = Ui.dp(this, v)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val land = resources.configuration.screenWidthDp >= 600   // TV / màn hình ngang
        val k = if (resources.configuration.screenWidthDp >= 900) 1.25f else 1f
        val textGravity = if (land) Gravity.START else Gravity.CENTER

        val root = LinearLayout(this).apply {
            orientation = if (land) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
            gravity = if (land) Gravity.CENTER else Gravity.CENTER_HORIZONTAL
            setBackgroundColor(Ui.BG)
            if (land) setPadding(dp(48), dp(24), dp(48), dp(24))
            else setPadding(dp(20), dp(40), dp(20), dp(20))
        }
        val info = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = if (land) Gravity.CENTER_VERTICAL else Gravity.CENTER_HORIZONTAL
        }
        fun text(t: String, size: Float, color: Int) = TextView(this).apply {
            text = t; textSize = size * k; setTextColor(color); gravity = textGravity
        }

        info.addView(text("Nhận link qua LAN", 24f, Ui.TEXT))
        info.addView(text("Thiết bị cùng Wi-Fi quét mã để gửi link vào app", 14f, Ui.MUTED))

        val ip = LinkServer.localIp()
        val status = text("Đang chờ link được gửi tới…", 15f, Ui.TEAL)

        if (ip == null) {
            info.addView(text("\nChưa kết nối Wi-Fi/LAN. Hãy kết nối mạng rồi mở lại.", 16f, Color.parseColor("#FF8A80")))
        } else {
            val token = (100000..999999).random().toString()
            val url = "http://$ip:${LinkServer.PORT}/?k=$token"

            val img = ImageView(this).apply {
                setImageBitmap(makeQr(url, 720))
                background = Ui.shape(Color.WHITE, dp(18).toFloat())
                setPadding(dp(14), dp(14), dp(14), dp(14))
            }
            val side = dp(if (land) 300 else 260)
            if (land) {
                // TV: mã QR bên trái, hướng dẫn bên phải
                root.addView(img, LinearLayout.LayoutParams(side, side).apply { rightMargin = dp(48) })
            } else {
                info.addView(img, LinearLayout.LayoutParams(side, side).apply { topMargin = dp(24) })
            }
            info.addView(text(url, 16f, Ui.TEXT).apply { setPadding(0, dp(14), 0, dp(4)) })
            info.addView(text("1. Quét mã  2. Dán link  3. Bấm Gửi", 14f, Ui.MUTED))
            info.addView(status.apply { setPadding(0, dp(18), 0, 0) })

            server = LinkServer(token) { cat, title, link ->
                LinkStore.add(this, cat, title, link)
                runOnUiThread {
                    status.text = "Đã nhận: $title"
                    startActivity(
                        Intent(this, PlayerActivity::class.java)
                            .putExtra("url", link).putExtra("title", title)
                    )
                }
            }.also { it.start() }
        }

        val stop = Ui.button(this, "Dừng chia sẻ", false, 14f * k).apply { setOnClickListener { finish() } }
        info.addView(stop, LinearLayout.LayoutParams(if (land) dp(260) else -1, dp((48 * k).toInt())).apply { topMargin = dp(24) })

        if (land) root.addView(info, LinearLayout.LayoutParams(0, -2, 1f)) else root.addView(info)
        setContentView(root)
    }

    private fun makeQr(text: String, size: Int): Bitmap {
        val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size)
        val px = IntArray(size * size) { i -> if (m.get(i % size, i / size)) Color.BLACK else Color.WHITE }
        return Bitmap.createBitmap(px, size, size, Bitmap.Config.ARGB_8888)
    }

    override fun onDestroy() { super.onDestroy(); server?.stop() }
}
