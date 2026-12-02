package com.example.sheetplayer

import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.GridView
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class Item(val category: String, val title: String, val note: String, val link: String)

data class Match(
    val ts: Long, val home: String, val away: String,
    val hs: Int?, val aws: Int?, val league: String
)

class MainActivity : AppCompatActivity() {

    companion object {
        // Dữ liệu Arsenal chỉ tải 1 lần mỗi lần mở app
        private var cached: Pair<List<Match>, List<Match>>? = null
    }

    // >>> DÁN URL APPS SCRIPT (đuôi /exec) CỦA BẠN VÀO ĐÂY <<<
    private val apiUrl = "https://script.google.com/macros/s/XXXXXXXX/exec"

    private var remote = listOf<Item>()
    private var shown = listOf<Item>()
    private var selectedCat = "Tất cả"

    private lateinit var adapter: CardAdapter
    private lateinit var status: TextView
    private lateinit var chips: LinearLayout
    private lateinit var grid: GridView
    private lateinit var arsenalRow: LinearLayout

    // Màn hình rộng (TV, tablet) dùng chữ to hơn và nhiều cột hơn
    private val widthDp by lazy { resources.configuration.screenWidthDp }
    private val wide by lazy { widthDp >= 600 }
    private val k by lazy { if (widthDp >= 900) 1.25f else 1f }
    private val cols by lazy { if (widthDp >= 900) 3 else if (widthDp >= 600) 2 else 1 }

    private fun dp(v: Int) = Ui.dp(this, v)
    private fun dk(v: Int) = Ui.dp(this, (v * k).toInt())
    private fun sp(v: Float) = v * k

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Ui.BG)
            if (wide) setPadding(dp(48), dp(24), dp(48), dp(12))
            else setPadding(dp(18), dp(32), dp(18), dp(8))
        }

        // Thanh đầu: logo, tên, nút Cập nhật, nút QR
        val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        header.addView(ImageView(this).apply { setImageResource(R.drawable.logo) },
            LinearLayout.LayoutParams(dk(46), dk(46)))
        header.addView(TextView(this).apply {
            text = "loanTV"; textSize = if (wide) 28f else 20f; typeface = Typeface.DEFAULT_BOLD
            setTextColor(Ui.TEXT); setPadding(dp(12), 0, 0, 0); maxLines = 1
        }, LinearLayout.LayoutParams(0, -2, 1f))
        val padH = if (wide) dp(20) else dp(12)
        header.addView(Ui.button(this, "Cập nhật", true, sp(14f)).apply {
            setPadding(padH, 0, padH, 0); setOnClickListener { refresh() }
        }, LinearLayout.LayoutParams(-2, dk(44)).apply { rightMargin = dp(8) })
        header.addView(Ui.button(this, "QR", false, sp(14f)).apply {
            setPadding(padH, 0, padH, 0)
            setOnClickListener { startActivity(Intent(this@MainActivity, QrActivity::class.java)) }
        }, LinearLayout.LayoutParams(-2, dk(44)))
        root.addView(header)

        status = TextView(this).apply {
            textSize = sp(13f); setTextColor(Ui.MUTED); setPadding(dp(2), dp(10), 0, dp(10))
        }
        root.addView(status)

        // Hàng nút lọc danh mục
        chips = LinearLayout(this)
        root.addView(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(chips)
        }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) })

        // Lưới thẻ (1 cột trên điện thoại, 3 cột trên TV)
        grid = GridView(this).apply {
            numColumns = cols
            horizontalSpacing = dp(14)
            verticalSpacing = dp(14)
            stretchMode = GridView.STRETCH_COLUMN_WIDTH
            selector = ColorDrawable(Color.TRANSPARENT)
            isVerticalScrollBarEnabled = false
            clipToPadding = false
            setPadding(dp(3), dp(3), dp(3), dp(12))
        }
        adapter = CardAdapter()
        grid.adapter = adapter
        grid.setOnItemClickListener { _, _, pos, _ ->
            startActivity(
                Intent(this, PlayerActivity::class.java)
                    .putExtra("url", shown[pos].link)
                    .putExtra("title", shown[pos].title)
            )
        }
        grid.setOnItemLongClickListener { _, _, pos, _ ->
            if (shown[pos].note == "gửi qua LAN") {
                LinkStore.remove(this, shown[pos].link)
                rebuild()
                Toast.makeText(this, "Đã xóa link đã gửi", Toast.LENGTH_SHORT).show()
            }
            true
        }
        root.addView(grid, LinearLayout.LayoutParams(-1, 0, 1f))

        // Khu vực Arsenal: 2 trận vừa đá + 3 trận sắp tới (chỉ tải khi mở app)
        val panelTitle = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(dp(2), dp(6), 0, dp(8))
        }
        panelTitle.addView(TextView(this).apply {
            text = "ARSENAL"; textSize = sp(14f); typeface = Typeface.DEFAULT_BOLD
            setTextColor(Ui.TEAL)
        })
        panelTitle.addView(TextView(this).apply {
            text = "  ·  2 trận vừa đá và 3 trận sắp tới"; textSize = sp(12f); setTextColor(Ui.MUTED)
        })
        root.addView(panelTitle)
        arsenalRow = LinearLayout(this)
        root.addView(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(arsenalRow)
        }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(4) })
        setContentView(root)

        rebuild()
        refresh()
        loadArsenal()
    }

    override fun onResume() {
        super.onResume()
        if (::adapter.isInitialized) rebuild()
    }

    private fun refresh() {
        status.text = "Đang cập nhật…"
        Thread {
            try {
                val sep = if (apiUrl.contains("?")) "&" else "?"
                val c = URL(apiUrl + sep + "t=" + System.currentTimeMillis()).openConnection() as HttpURLConnection
                c.useCaches = false
                c.connectTimeout = 15000
                c.readTimeout = 20000
                c.instanceFollowRedirects = true
                val arr = JSONArray(c.inputStream.bufferedReader().readText())
                val parsed = (0 until arr.length()).map { i ->
                    val o = arr.getJSONObject(i)
                    Item(o.optString("category"), o.optString("title"), o.optString("note"), o.optString("url"))
                }
                runOnUiThread {
                    remote = parsed
                    rebuild()
                    val t = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
                    status.text = "Đã cập nhật lúc $t · ${parsed.size} link"
                    if (!grid.hasFocus() && shown.isNotEmpty()) grid.requestFocus()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    status.text = "Lỗi cập nhật: ${e.message}"
                    Toast.makeText(this, "Không cập nhật được, kiểm tra mạng", Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    private fun rebuild() {
        val all = LinkStore.all(this) + remote
        val cats = listOf("Tất cả") + all.map { it.category }.filter { it.isNotBlank() }.distinct()
        if (selectedCat !in cats) selectedCat = "Tất cả"

        chips.removeAllViews()
        for (cat in cats) {
            val on = cat == selectedCat
            val fill = if (on) Ui.TEAL else Ui.CARD
            val r = dk(20).toFloat()
            chips.addView(TextView(this).apply {
                text = cat; textSize = sp(14f); typeface = Typeface.DEFAULT_BOLD
                setTextColor(if (on) Ui.BG else Ui.TEXT)
                setPadding(dk(16), dk(9), dk(16), dk(9))
                background = Ui.states(Ui.shape(fill, r), Ui.shape(fill, r, dp(3), Color.WHITE))
                isFocusable = true; isClickable = true
                setOnClickListener { selectedCat = cat; rebuild() }
            }, LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(8) })
        }

        shown = all.filter { selectedCat == "Tất cả" || it.category == selectedCat }
        adapter.data = shown
        adapter.notifyDataSetChanged()
    }

    // ---------- Arsenal ----------
    private fun setArsenalMessage(m: String) {
        arsenalRow.removeAllViews()
        arsenalRow.addView(TextView(this).apply {
            text = m; textSize = sp(13f); setTextColor(Ui.MUTED)
        })
    }

    private fun loadArsenal() {
        cached?.let { renderArsenal(it.first, it.second); return }
        setArsenalMessage("Đang tải lịch đấu Arsenal…")
        Thread {
            val prefs = getSharedPreferences("arsenal", 0)
            var raw: String?
            try {
                val sep = if (apiUrl.contains("?")) "&" else "?"
                val c = URL(apiUrl + sep + "type=arsenal&t=" + System.currentTimeMillis())
                    .openConnection() as HttpURLConnection
                c.useCaches = false
                c.connectTimeout = 15000
                c.readTimeout = 25000
                c.instanceFollowRedirects = true
                val text = c.inputStream.bufferedReader().readText()
                JSONArray(text) // kiểm tra dữ liệu hợp lệ
                raw = text
                prefs.edit().putString("last", text).apply()
            } catch (_: Exception) {
                raw = prefs.getString("last", null) // lỗi mạng: dùng dữ liệu lần trước
            }
            val parsed = raw?.let { parseArsenal(it) }
            runOnUiThread {
                if (parsed == null || (parsed.first.isEmpty() && parsed.second.isEmpty())) {
                    setArsenalMessage("Không tải được lịch đấu Arsenal")
                } else {
                    cached = parsed
                    renderArsenal(parsed.first, parsed.second)
                }
            }
        }.start()
    }

    private fun parseArsenal(text: String): Pair<List<Match>, List<Match>>? = try {
        val arr = JSONArray(text)
        val done = mutableListOf<Match>()
        val next = mutableListOf<Match>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val m = Match(
                o.optLong("ts"), o.optString("home"), o.optString("away"),
                if (o.isNull("hs")) null else o.optInt("hs"),
                if (o.isNull("aw")) null else o.optInt("aw"),
                o.optString("league")
            )
            if (o.optBoolean("done")) done.add(m) else next.add(m)
        }
        Pair(done.sortedBy { it.ts }.takeLast(2), next.sortedBy { it.ts }.take(3))
    } catch (_: Exception) {
        null
    }

    private fun renderArsenal(done: List<Match>, next: List<Match>) {
        arsenalRow.removeAllViews()
        if (done.isEmpty() && next.isEmpty()) { setArsenalMessage("Chưa có dữ liệu trận đấu Arsenal"); return }
        val cardW = dp(if (wide) (widthDp - 96 - 32) / 5 else 170)
        for (m in done) arsenalRow.addView(matchCard(m, true),
            LinearLayout.LayoutParams(cardW, -2).apply { rightMargin = dp(8) })
        for (m in next) arsenalRow.addView(matchCard(m, false),
            LinearLayout.LayoutParams(cardW, -2).apply { rightMargin = dp(8) })
    }

    private val dayNames = arrayOf("CN", "T2", "T3", "T4", "T5", "T6", "T7")

    private fun matchCard(m: Match, finished: Boolean): View {
        val cal = Calendar.getInstance().apply { timeInMillis = m.ts }
        var date = "${dayNames[cal.get(Calendar.DAY_OF_WEEK) - 1]}, " +
            "${cal.get(Calendar.DAY_OF_MONTH)}/${cal.get(Calendar.MONTH) + 1}"
        if (!finished) date += String.format(Locale.US, " · %02d:%02d",
            cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE))

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = Ui.shape(Ui.CARD, dp(14).toFloat())
        }
        val top = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        top.addView(TextView(this).apply {
            text = date; textSize = sp(12f); setTextColor(Ui.MUTED); maxLines = 1
        }, LinearLayout.LayoutParams(0, -2, 1f))
        if (finished && m.hs != null && m.aws != null) {
            val hs: Int = m.hs
            val aw: Int = m.aws
            val ars = if (m.home.contains("Arsenal")) hs else aw
            val opp = if (m.home.contains("Arsenal")) aw else hs
            val (label, color) = when {
                ars > opp -> "Thắng" to Ui.TEAL
                ars < opp -> "Thua" to Color.parseColor("#FF8A80")
                else -> "Hòa" to Ui.MUTED
            }
            top.addView(TextView(this).apply {
                text = label; textSize = sp(12f); typeface = Typeface.DEFAULT_BOLD; setTextColor(color)
            })
        }
        card.addView(top)

        val league = when {
            m.league.contains("Premier", true) -> "Ngoại hạng Anh"
            m.league.contains("Champions", true) -> "Cúp C1 châu Âu"
            else -> m.league.take(20)
        }
        card.addView(TextView(this).apply {
            text = league; textSize = sp(11f); setTextColor(Ui.MUTED); maxLines = 1
            ellipsize = TextUtils.TruncateAt.END; setPadding(0, dp(2), 0, dp(4))
        })
        card.addView(teamRow(m.home, if (finished) m.hs else null))
        card.addView(teamRow(m.away, if (finished) m.aws else null))
        return card
    }

    private fun teamRow(name: String, score: Int?): View = LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL
        setPadding(0, dp(3), 0, 0)
        addView(TextView(this@MainActivity).apply {
            text = name; textSize = sp(14f); setTextColor(Ui.TEXT); maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            if (name.contains("Arsenal")) typeface = Typeface.DEFAULT_BOLD
        }, LinearLayout.LayoutParams(0, -2, 1f))
        if (score != null) addView(TextView(this@MainActivity).apply {
            text = score.toString(); textSize = sp(15f); typeface = Typeface.DEFAULT_BOLD
            setTextColor(Ui.TEXT)
        })
    }

    private fun fmt(url: String): String {
        val ext = url.substringBefore("?").substringAfterLast('.', "").lowercase()
        return if (ext.length in 2..4) ext.uppercase() else "LINK"
    }

    private inner class CardAdapter : BaseAdapter() {
        var data = listOf<Item>()
        override fun getCount() = data.size
        override fun getItem(position: Int) = data[position]
        override fun getItemId(position: Int) = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val it = data[position]
            val r = dp(16).toFloat()
            val row = LinearLayout(this@MainActivity).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(14), dp(14), dp(14), dp(14))
                background = Ui.states(
                    Ui.shape(Ui.CARD, r),
                    Ui.shape(Ui.CARD_FOCUS, r, dp(3), Ui.TEAL)
                )
            }
            row.addView(TextView(this@MainActivity).apply {
                text = "▶"; textSize = sp(18f); gravity = Gravity.CENTER
                setTextColor(Ui.BG)
                background = Ui.shape(Ui.TEAL, dp(12).toFloat())
            }, LinearLayout.LayoutParams(dk(48), dk(48)))

            val col = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.VERTICAL }
            col.addView(TextView(this@MainActivity).apply {
                text = it.title; textSize = sp(17f); typeface = Typeface.DEFAULT_BOLD
                setTextColor(Ui.TEXT); maxLines = 1
            })
            col.addView(TextView(this@MainActivity).apply {
                text = "${it.category} · ${fmt(it.link)}"; textSize = sp(13f)
                setTextColor(Ui.MUTED); setPadding(0, dp(2), 0, 0)
            })
            row.addView(col, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(14) })
            return row
        }
    }
}
