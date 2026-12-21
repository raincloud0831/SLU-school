package com.slu.campus.online

import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser

/**
 * The school OPAC is an old ASP.NET WebForms application: every screen is server-rendered HTML
 * and every action is a full form postback. These parsers keep all selectors and field names in
 * one testable place; credentials and cookies never pass through this file.
 */
object LibraryPageParser {

    private val LOAN_LABELS = listOf(
        "馆藏号", "馆藏地", "续借次数", "借书时间", "应还日期", "超期情况",
    )
    private val BOOK_LABELS = listOf(
        "丛书名", "责任者", "ISBN", "索书号", "中图分类", "价格",
        "出版地", "主题词", "文献类型", "出版时间", "出版社", "语种",
    )
    private val SEARCH_LABELS = listOf(
        "索书号", "责任者", "出版社", "出版时间", "ISBN", "中图分类",
        "主题词", "主题", "语种", "价格", "文献类型", "标准号", "丛书名",
        "分类号", "载体形态", "附注", "摘要", "版本",
    )

    fun isLoginPage(html: String): Boolean {
        val doc = runCatching { Jsoup.parse(html) }.getOrNull() ?: return false
        if (doc.selectFirst("input[type=password][name=TextBox2]") != null) return true
        if (doc.selectFirst("form#form1 input[name=TextBox1]") != null) return true
        val text = normalize(doc.text())
        return text.contains("我的图书馆登录") || text.contains("My Library Login")
    }

    fun parseLoans(html: String): List<LibraryLoan> {
        val doc = Jsoup.parse(html)
        val grid = findTable(doc, "GridView1")
            ?: throw LibraryParseException("借阅页面中没有找到借阅列表")
        val loans = mutableListOf<LibraryLoan>()
        rowsOf(grid).forEachIndexed { index, row ->
            val text = normalize(row.text())
            if (!text.contains("馆藏号") || !text.contains("借书时间")) return@forEachIndexed
            val checkbox = row.selectFirst("input[type=checkbox]")
            val checkboxName = checkbox?.attr("name")?.takeIf { it.isNotBlank() }
            val renewable = checkbox != null && !checkbox.hasAttr("disabled")
            val rawTitle = text.substringBefore("馆藏号").trim()
            val title = rawTitle.replace(Regex("^(?:(?:可续借|不可续借|已超期|超期)\\s*)+"), "").trim()
            val callNumber = fieldAfter(text, "馆藏号", LOAN_LABELS).substringBefore("馆藏地").trim()
            val location = fieldAfter(text, "馆藏地", LOAN_LABELS).trim()
            val renewCount = Regex("""\d+""").find(fieldAfter(text, "续借次数", LOAN_LABELS))?.value?.toIntOrNull()
            val borrowDate = fieldAfter(text, "借书时间", LOAN_LABELS).trim()
            val dueDate = fieldAfter(text, "应还日期", LOAN_LABELS).trim()
            val overdueText = fieldAfter(text, "超期情况", emptyList()).trim()
            val key = checkboxName ?: "loan-${index}-${callNumber}-${dueDate}"
            loans += LibraryLoan(
                key = key,
                title = title.ifBlank { "未命名图书" },
                callNumber = callNumber,
                location = location,
                renewCount = renewCount,
                borrowDate = borrowDate,
                dueDate = dueDate,
                overdueText = overdueText,
                renewable = renewable,
                checkboxName = checkboxName,
            )
        }
        return loans
    }

    fun parseHistory(html: String): List<LibraryHistoryItem> {
        val doc = Jsoup.parse(html)
        val grid = findTable(doc, "GridView1") ?: return emptyList()
        val result = mutableListOf<LibraryHistoryItem>()
        var headers: List<String> = emptyList()
        for (row in rowsOf(grid)) {
            val cells = cellTexts(row)
            if (
                headers.isEmpty() &&
                cells.any { (it.contains("书名") || it.contains("题名")) && it.length <= 20 } &&
                cells.any { it.contains("馆藏号") || it.contains("条码号") || it.contains("索书号") || it.contains("借阅时间") || it.contains("借书时间") }
            ) {
                headers = cells
                continue
            }
            if (cells.size < 3) continue
            fun columnValue(vararg labels: String): String {
                val index = headers.indexOfFirst { header -> labels.any { header.contains(it) } }
                return if (index >= 0) cells.getOrNull(index).orEmpty().trim() else ""
            }
            val title: String
            val callNumber: String
            val borrowDate: String
            val renewDate: String
            val returnDate: String
            if (headers.isNotEmpty()) {
                title = columnValue("书名", "题名")
                callNumber = columnValue("馆藏号", "条码号", "索书号")
                borrowDate = columnValue("借阅时间", "借书时间")
                renewDate = columnValue("续借时间", "续借日期")
                returnDate = columnValue("归还时间", "还书时间")
            } else {
                if (cells.size < 4) continue
                val offset = cells.size - 4
                title = cells[offset].trim()
                callNumber = cells[offset + 1].trim()
                borrowDate = cells[offset + 2].trim()
                renewDate = ""
                returnDate = cells[offset + 3].trim()
            }
            if (title.isBlank() || title == "&nbsp;") continue
            if (title.all { it.isDigit() || it == '.' || it == ' ' } && borrowDate.isBlank() && returnDate.isBlank()) continue
            result += LibraryHistoryItem(
                title = title,
                callNumber = callNumber,
                borrowDate = borrowDate,
                returnDate = returnDate,
                renewDate = renewDate,
            )
        }
        return result
    }

    fun parseSearchResults(html: String): List<LibraryBookResult> {
        val doc = Jsoup.parse(html)
        val grid = findTable(doc, "GridView1") ?: return emptyList()
        val result = LinkedHashMap<String, LibraryBookResult>()
        for (anchor in grid.select("a[href*=Book.aspx]")) {
            val href = anchor.attr("href")
            val id = Regex("""[?&]id=([^&]+)""").find(href)?.groupValues?.get(1)?.trim().orEmpty()
            if (id.isBlank() || id in result) continue
            val row = anchor.parents().firstOrNull { nearestTable(it) === grid } ?: continue
            val text = normalize(row.text())
            val title = normalize(anchor.text()).ifBlank { text.substringBefore("索书号").trim() }
            val callNumber = fieldAfter(text, "索书号", SEARCH_LABELS)
                .substringBefore("责任者").trim()
            result[id] = LibraryBookResult(
                id = id,
                title = title.ifBlank { "未命名图书" },
                callNumber = callNumber,
                author = fieldAfter(text, "责任者", SEARCH_LABELS).substringBefore("出版社").trim(),
                publisher = fieldAfter(text, "出版社", SEARCH_LABELS).substringBefore("出版时间").trim(),
                publishDate = fieldAfter(text, "出版时间", SEARCH_LABELS).trim(),
            )
        }
        return result.values.toList()
    }

    /** Reads the total page count from the AspNetPager used on the quick-search page. */
    fun parseSearchPageCount(html: String): Int {
        val doc = Jsoup.parse(html)
        val pager = doc.selectFirst("[id$=AspNetPager1]") ?: return 1
        val fragment = pager.outerHtml()
        val postbackPages = Regex(
            """__doPostBack\('ctl00${'$'}ContentPlaceHolder1${'$'}AspNetPager1','(\d+)'\)""",
        ).findAll(fragment).mapNotNull { it.groupValues[1].toIntOrNull() }.toList()
        val optionPages = pager.select("option").mapNotNull { it.attr("value").toIntOrNull() }
        return maxOf(1, (postbackPages + optionPages).maxOrNull() ?: 1)
    }

    data class HistoryPagerInfo(
        val eventTarget: String,
        val argPrefix: String,
        val totalPages: Int,
    )

    /**
     * Detects ASP.NET GridView `Page$Next` postback buttons (e.g. `input[type=image]` with
     * `onclick="javascript:__doPostBack('ctl00$ContentPlaceHolder1$GridView1','Page$Next');..."`).
     * Uses Jsoup attribute extraction so HTML-encoded quotes (`&#39;`) are decoded automatically.
     */
    fun parseHistoryNextPage(html: String): Pair<String, String>? {
        val doc = Jsoup.parse(html)
        val regex = Regex("""__doPostBack\(\s*['"]([^'"]+)['"]\s*,\s*['"](Page\${'$'}Next)['"]\s*\)""")
        for (el in doc.select("input[onclick], a[href], a[onclick]")) {
            val raw = el.attr("onclick").ifBlank { el.attr("href") }
            val match = regex.find(raw)
            if (match != null) {
                return match.groupValues[1] to match.groupValues[2]
            }
        }
        return null
    }

    /**
     * Detects pagination on BorrowHistory.aspx — supporting both AspNetPager and built-in
     * ASP.NET GridView pagination (`Page$2`, `Page$3`, ...).
     */
    fun parseHistoryPager(html: String): HistoryPagerInfo? {
        val aspPages = parseSearchPageCount(html)
        if (aspPages > 1) {
            return HistoryPagerInfo(
                eventTarget = "ctl00\$ContentPlaceHolder1\$AspNetPager1",
                argPrefix = "",
                totalPages = aspPages,
            )
        }
        val gridPagerMatches = Regex(
            """__doPostBack\('([^']*GridView[^']*)','Page\$(\d+)'\)""",
        ).findAll(html).toList()
        if (gridPagerMatches.isNotEmpty()) {
            val target = gridPagerMatches.first().groupValues[1]
            val maxPage = gridPagerMatches.mapNotNull { it.groupValues[2].toIntOrNull() }.maxOrNull() ?: 1
            if (maxPage > 1) {
                return HistoryPagerInfo(
                    eventTarget = target,
                    argPrefix = "Page$",
                    totalPages = maxPage,
                )
            }
        }
        return null
    }

    fun parseBookDetail(html: String, requestedId: String): LibraryBookDetail {
        val doc = Jsoup.parse(html)
        val details = doc.selectFirst("[id$=DetailsView1]")
            ?: throw LibraryParseException("图书详情页面结构无法识别")
        val detailText = normalize(details.text())
        val firstLabelAt = BOOK_LABELS.mapNotNull { label ->
            Regex("""\s*${Regex.escape(label)}\s*[:：]""").find(detailText)?.range?.first
        }.minOrNull() ?: detailText.length
        val title = detailText.substring(0, firstLabelAt).trim().ifBlank { "未命名图书" }
        fun value(label: String): String = fieldAfter(detailText, label, BOOK_LABELS).trim()
        val rawCallNumber = value("索书号").substringBefore("（").substringBefore("(").trim()
        val holdings = parseHoldings(doc)
        return LibraryBookDetail(
            id = requestedId,
            title = title,
            author = value("责任者"),
            seriesName = value("丛书名"),
            isbn = value("ISBN").substringBefore("索书号").trim(),
            callNumber = rawCallNumber,
            clc = value("中图分类").substringBefore("价格").trim(),
            price = value("价格").substringBefore("出版地").trim(),
            publisher = value("出版社"),
            publishDate = value("出版时间"),
            subject = value("主题词").substringBefore("文献类型").trim(),
            language = value("语种"),
            docType = value("文献类型").substringBefore("出版时间").trim(),
            holdings = holdings,
        )
    }

    /** Extracts a JavaScript alert/confirm message from a postback response, if present. */
    fun parseAlert(html: String): String {
        val doc = runCatching { Jsoup.parse(html) }.getOrNull()
        if (doc != null) {
            for (script in doc.select("script")) {
                val text = script.data().ifBlank { script.html() }
                val match = Regex("""(?:alert|confirm)\s*\(\s*(["'])(.*?)\1\s*\)""", RegexOption.DOT_MATCHES_ALL)
                    .find(text)
                if (match != null) {
                    return Parser.unescapeEntities(
                        match.groupValues[2].replace("\\n", "\n").replace("\\'", "'").replace("\\\"", "\""),
                        false,
                    ).trim()
                }
            }
        }
        val rawMatch = Regex("""(?:alert|confirm)\s*\(\s*(["'])(.*?)\1\s*\)""", RegexOption.DOT_MATCHES_ALL).find(html)
        return rawMatch?.let {
            Parser.unescapeEntities(it.groupValues[2].replace("\\n", "\n"), false).trim()
        }.orEmpty()
    }

    /**
     * Collects the successful ASP.NET form fields from a page so the next POST can be built
     * without understanding the server-side view state.
     */
    fun formFields(html: String): LinkedHashMap<String, String> {
        val doc = Jsoup.parse(html)
        val form = doc.selectFirst("form#aspnetForm") ?: doc.selectFirst("form") ?: return linkedMapOf()
        val fields = linkedMapOf<String, String>()
        for (input in form.select("input[name]")) {
            val name = input.attr("name")
            val type = input.attr("type").lowercase()
            when (type) {
                "checkbox", "radio" -> if (input.hasAttr("checked")) {
                    fields[name] = input.attr("value").ifBlank { "on" }
                }
                "submit", "button", "image", "file", "reset" -> Unit
                else -> fields[name] = input.attr("value")
            }
        }
        for (select in form.select("select[name]")) {
            val selected = select.selectFirst("option[selected]") ?: select.selectFirst("option")
            if (selected != null) fields[select.attr("name")] = selected.attr("value")
        }
        for (textarea in form.select("textarea[name]")) {
            fields[textarea.attr("name")] = textarea.text()
        }
        return fields
    }

    private fun parseHoldings(doc: Document): List<LibraryHolding> {
        val grid = findTable(doc, "GridView1") ?: return emptyList()
        val rows = rowsOf(grid)
        if (rows.isEmpty()) return emptyList()
        val headerCells = cellTexts(rows.first())
        if (headerCells.isEmpty()) return emptyList()
        val index = headerCells.withIndex().associate { (i, value) -> value to i }
        val locationIndex = index.entries.firstOrNull { it.key.contains("馆藏地") }?.value ?: return emptyList()
        val callIndex = index.entries.firstOrNull { it.key.contains("馆藏号") }?.value
        val barcodeIndex = index.entries.firstOrNull { it.key.contains("条码号") }?.value
        val rackIndex = index.entries.firstOrNull { it.key.contains("密集架") }?.value
        val borrowIndex = index.entries.firstOrNull { it.key.contains("借出时间") }?.value
        val dueIndex = index.entries.firstOrNull { it.key.contains("应还日期") }?.value
        val result = mutableListOf<LibraryHolding>()
        for (row in rows.drop(1)) {
            val cells = cellTexts(row)
            if (cells.size <= locationIndex) continue
            val location = cells[locationIndex].trim()
            if (location.isBlank()) continue
            result += LibraryHolding(
                location = location,
                callNumber = callIndex?.let { cells.getOrNull(it) }.orEmpty().trim(),
                barcode = barcodeIndex?.let { cells.getOrNull(it) }.orEmpty().trim(),
                denseRack = rackIndex?.let { cells.getOrNull(it) }.orEmpty().trim(),
                borrowTime = borrowIndex?.let { cells.getOrNull(it) }.orEmpty().trim(),
                dueDate = dueIndex?.let { cells.getOrNull(it) }.orEmpty().trim(),
            )
        }
        return result
    }

    private fun findTable(doc: Document, idSuffix: String): Element? =
        doc.select("table").firstOrNull { it.id().endsWith(idSuffix) }

    private fun nearestTable(element: Element): Element? =
        element.parents().firstOrNull { it.tagName() == "table" }

    private fun rowsOf(grid: Element): List<Element> =
        grid.select("tr").filter { nearestTable(it) === grid }

    private fun cellTexts(row: Element): List<String> {
        val direct = row.children().filter { it.tagName() == "td" || it.tagName() == "th" }
            .map { normalize(it.text()) }
        if (direct.size >= 4) return direct
        return row.select("td, th").filter { it.select("table").isEmpty() }.map { normalize(it.text()) }
    }

    private fun fieldAfter(text: String, label: String, allLabels: List<String>): String {
        val startRegex = Regex("""${Regex.escape(label)}\s*(?:\([^)]*\))?\s*[:：]\s*""")
        val startMatch = startRegex.find(text) ?: return ""
        val start = startMatch.range.last + 1
        if (start >= text.length) return ""
        val tail = text.substring(start)
        val end = allLabels.asSequence()
            .filter { it != label }
            .mapNotNull { other ->
                Regex("""\s+${Regex.escape(other)}\s*(?:\([^)]*\))?\s*[:：]""").find(tail)?.range?.first
            }
            .filter { it >= 0 }
            .minOrNull() ?: tail.length
        return tail.substring(0, end)
    }

    private fun normalize(text: String): String =
        text.replace('\u00A0', ' ').replace(Regex("""\s+"""), " ").trim()
}
