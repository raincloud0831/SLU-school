package com.slu.campus.online

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class LibraryPageParserTest {

    @Test
    fun parsesCurrentLoansWithNestedGridViewLayout() {
        val html = """
            <html><body><form id="aspnetForm">
              <table id="ctl00_ContentPlaceHolder1_GridView1">
                <tr>
                  <td>可续借<input type="checkbox" id="ctl00_ContentPlaceHolder1_GridView1_ctl02_CheckBox1"
                      name="ctl00${'$'}ContentPlaceHolder1${'$'}GridView1${'$'}ctl02${'$'}CheckBox1" /></td>
                  <td><table>
                    <tr><td>图书馆借阅系统测试图书甲</td></tr>
                    <tr><td>馆藏号: 1494333</td><td>馆藏地: 第三书库</td><td>续借次数: 0</td></tr>
                    <tr><td>借书时间: 2026-12-14 10:12:03</td><td>应还日期: 2027-01-13</td><td>超期情况: -24 天</td></tr>
                  </table></td>
                </tr>
                <tr>
                  <td>不可续借<input type="checkbox" disabled="disabled" name="ctl00${'$'}ContentPlaceHolder1${'$'}GridView1${'$'}ctl03${'$'}CheckBox1" /></td>
                  <td><table>
                    <tr><td>图书馆借阅系统测试图书乙</td></tr>
                    <tr><td>馆藏号: 1172920</td><td>馆藏地: 第二书库</td><td>续借次数: 2</td></tr>
                    <tr><td>借书时间: 2026-11-01 09:00:00</td><td>应还日期: 2026-12-01</td><td>超期情况: 3 天</td></tr>
                  </table></td>
                </tr>
                <tr>
                  <td><table>
                    <tr><td>图书馆借阅系统测试图书丙</td></tr>
                    <tr><td>馆藏号: 1000001</td><td>馆藏地: 第一书库</td><td>续借次数: 1</td></tr>
                    <tr><td>借书时间: 2026-12-01 08:00:00</td><td>应还日期: 2026-12-21</td><td>超期情况: 0 天</td></tr>
                  </table></td>
                </tr>
              </table>
            </form></body></html>
        """.trimIndent()

        val loans = LibraryPageParser.parseLoans(html)

        assertEquals(3, loans.size)
        val first = loans[0]
        assertEquals("图书馆借阅系统测试图书甲", first.title)
        assertEquals("1494333", first.callNumber)
        assertEquals("第三书库", first.location)
        assertEquals(0, first.renewCount)
        assertEquals("2026-12-14 10:12:03", first.borrowDate)
        assertEquals("2027-01-13", first.dueDate)
        assertEquals("-24 天", first.overdueText)
        assertTrue(first.renewable)
        assertEquals("ctl00${'$'}ContentPlaceHolder1${'$'}GridView1${'$'}ctl02${'$'}CheckBox1", first.checkboxName)
        assertEquals(LocalDate.of(2027, 1, 13), first.dueLocalDate)

        val second = loans[1]
        assertEquals("图书馆借阅系统测试图书乙", second.title)
        assertFalse(second.renewable)
        assertEquals(2, second.renewCount)
        assertEquals(3, second.overdueDays)

        val third = loans[2]
        assertEquals("图书馆借阅系统测试图书丙", third.title)
        assertFalse(third.renewable)
        assertNull(third.checkboxName)
        assertTrue(third.key.startsWith("loan-2-"))
    }

    @Test
    fun parsesBorrowHistoryAndSkipsHeader() {
        val html = """
            <table id="ctl00_ContentPlaceHolder1_GridView1">
              <tr><th>书名</th><th>馆藏号</th><th>借阅时间</th><th>归还时间</th></tr>
              <tr><td>信号与系统</td><td>2345678</td><td>2025-09-01 09:00:00</td><td>2025-10-01 10:00:00</td></tr>
              <tr><td>概率论与数理统计</td><td>3456789</td><td>2025-03-01</td><td>2025-04-01</td></tr>
            </table>
        """.trimIndent()

        val history = LibraryPageParser.parseHistory(html)

        assertEquals(2, history.size)
        assertEquals("信号与系统", history[0].title)
        assertEquals("2345678", history[0].callNumber)
        assertEquals("2025-09-01 09:00:00", history[0].borrowDate)
        assertEquals("2025-10-01 10:00:00", history[0].returnDate)
        assertEquals("概率论与数理统计", history[1].title)
    }

    @Test
    fun parsesBorrowHistoryByHeaderColumnsIncludingRenewTime() {
        val html = """
            <table id="ctl00_ContentPlaceHolder1_GridView1">
              <tr><th>书名</th><th>馆藏号</th><th>借阅时间</th><th>续借时间</th><th>归还时间</th></tr>
              <tr><td>续借中图书</td><td>1111111</td><td>2026-12-01 09:00:00</td><td>2026-12-20 10:00:00</td><td></td></tr>
              <tr><td>已归还图书</td><td>2222222</td><td>2026-11-01 09:00:00</td><td></td><td>2026-12-01 10:00:00</td></tr>
            </table>
        """.trimIndent()

        val history = LibraryPageParser.parseHistory(html)

        assertEquals(2, history.size)
        assertEquals("续借中图书", history[0].title)
        assertEquals("1111111", history[0].callNumber)
        assertEquals("2026-12-20 10:00:00", history[0].renewDate)
        assertEquals("", history[0].returnDate)
        assertEquals("已归还图书", history[1].title)
        assertEquals("", history[1].renewDate)
        assertEquals("2026-12-01 10:00:00", history[1].returnDate)
    }

    @Test
    fun parsesSearchPagerTotalPageCount() {
        val html = """
            <div id="ctl00_ContentPlaceHolder1_AspNetPager1">
              <a disabled>前页</a><span>1</span>
              <a href="javascript:__doPostBack('ctl00${'$'}ContentPlaceHolder1${'$'}AspNetPager1','2')">2</a>
              <a href="javascript:__doPostBack('ctl00${'$'}ContentPlaceHolder1${'$'}AspNetPager1','3')">3</a>
              <a href="javascript:__doPostBack('ctl00${'$'}ContentPlaceHolder1${'$'}AspNetPager1','2')">后页</a>
              <select name="ctl00${'$'}ContentPlaceHolder1${'$'}AspNetPager1_input">
                <option value="1">1</option><option value="2">2</option><option value="3">3</option>
              </select>
            </div>
        """.trimIndent()
        assertEquals(3, LibraryPageParser.parseSearchPageCount(html))
        assertEquals(1, LibraryPageParser.parseSearchPageCount("<div>no pager</div>"))

        val aspPager = LibraryPageParser.parseHistoryPager(html)
        assertNotNull(aspPager)
        assertEquals(3, aspPager!!.totalPages)
        assertEquals("", aspPager.argPrefix)

        val gridPagerHtml = """
            <table id="ctl00_ContentPlaceHolder1_GridView1">
              <tr><td><a href="javascript:__doPostBack('ctl00${'$'}ContentPlaceHolder1${'$'}GridView1','Page${'$'}2')">2</a></td>
              <td><a href="javascript:__doPostBack('ctl00${'$'}ContentPlaceHolder1${'$'}GridView1','Page${'$'}4')">4</a></td></tr>
            </table>
        """.trimIndent()
        val gridPager = LibraryPageParser.parseHistoryPager(gridPagerHtml)
        assertNotNull(gridPager)
        assertEquals(4, gridPager!!.totalPages)
        assertEquals("Page$", gridPager.argPrefix)
        assertEquals("ctl00\$ContentPlaceHolder1\$GridView1", gridPager.eventTarget)

        val nextBtnHtml = """
            <table id="ctl00_ContentPlaceHolder1_GridView1">
              <tr><td><input type="image" src="pic/NextPage.png" alt="&gt;"
                onclick="javascript:__doPostBack(&#39;ctl00${'$'}ContentPlaceHolder1${'$'}GridView1&#39;,&#39;Page${'$'}Next&#39;);return false;" /></td></tr>
            </table>
        """.trimIndent()
        val nextPage = LibraryPageParser.parseHistoryNextPage(nextBtnHtml)
        assertEquals("ctl00\$ContentPlaceHolder1\$GridView1" to "Page\$Next", nextPage)

        val lastPageHtml = """
            <table id="ctl00_ContentPlaceHolder1_GridView1">
              <tr><td><input type="image" src="pic/PrevPage.png" alt="&lt;"
                onclick="javascript:__doPostBack(&#39;ctl00${'$'}ContentPlaceHolder1${'$'}GridView1&#39;,&#39;Page${'$'}Prev&#39;);return false;" /></td></tr>
            </table>
        """.trimIndent()
        assertNull(LibraryPageParser.parseHistoryNextPage(lastPageHtml))
    }

    @Test
    fun parsesQuickSearchResultsWithEnglishLabelSuffixes() {
        val html = """
            <table id="ctl00_ContentPlaceHolder1_GridView1">
              <tr><td>
                <a href="Book.aspx?id=0121593034">高等数学辅导（测试）</a>
                索书号(Call Number)： O13 679 责任者(Author)： 测试作者
                出版社(Publisher)： 测试出版社 出版时间(Publish Date)： 2021
                主题词(Topic)： 高等数学 语种(Language)： chi
              </td></tr>
              <tr><td>
                <a href="Book.aspx?id=0121593034">重复结果应去重</a>
              </td></tr>
              <tr><td>
                <a href="/http/webvpn1234567890abcdef/Book.aspx?id=0100033437">第二本图书</a>
                索书号(Call Number)： TP3 123
              </td></tr>
            </table>
        """.trimIndent()

        val results = LibraryPageParser.parseSearchResults(html)

        assertEquals(2, results.size)
        assertEquals("0121593034", results[0].id)
        assertEquals("高等数学辅导（测试）", results[0].title)
        assertEquals("O13 679", results[0].callNumber)
        assertEquals("测试作者", results[0].author)
        assertEquals("测试出版社", results[0].publisher)
        assertEquals("2021", results[0].publishDate)
        assertEquals("0100033437", results[1].id)
        assertEquals("TP3 123", results[1].callNumber)
    }

    @Test
    fun parsesBookDetailAndHoldingsAvailability() {
        val html = """
            <table id="ctl00_ContentPlaceHolder1_DetailsView1">
              <tr><td>高等数学（测试版） 丛书名： 测试丛书 责任者 ： 测试作者
                ISBN ： 978-7-5170-2623-5 索书号： O13 679 (找书请记录索书号）
                中图分类 ： O13 价格： 24.80 出版地 ： 北京 主题词： 高等数学
                文献类型： 图书 出版时间： 2021 出版社： 测试出版社 语种： 汉语</td></tr>
            </table>
            <table id="ctl00_ContentPlaceHolder1_GridView1">
              <tr><th>馆藏地</th><th>馆藏号</th><th>条码号</th><th>密集架号</th><th>借出时间</th><th>应还日期</th></tr>
              <tr><td>第三书库</td><td>O13 679</td><td>1494333</td><td></td><td></td><td></td></tr>
              <tr><td>第二书库</td><td>O13 679</td><td>1494334</td><td>12</td><td>2026-10-01</td><td>2026-11-01</td></tr>
            </table>
        """.trimIndent()

        val detail = LibraryPageParser.parseBookDetail(html, "0121593034")

        assertEquals("0121593034", detail.id)
        assertEquals("高等数学（测试版）", detail.title)
        assertEquals("测试作者", detail.author)
        assertEquals("测试丛书", detail.seriesName)
        assertEquals("978-7-5170-2623-5", detail.isbn)
        assertEquals("O13 679", detail.callNumber)
        assertEquals("O13", detail.clc)
        assertEquals("24.80", detail.price)
        assertEquals("测试出版社", detail.publisher)
        assertEquals("2021", detail.publishDate)
        assertEquals("高等数学", detail.subject)
        assertEquals("图书", detail.docType)
        assertEquals("汉语", detail.language)
        assertEquals(2, detail.holdings.size)
        assertTrue(detail.holdings[0].isAvailable)
        assertFalse(detail.holdings[1].isAvailable)
        assertEquals("12", detail.holdings[1].denseRack)
        assertEquals(1, detail.availableCount)
    }

    @Test
    fun recognizesLoginPageAndExtractsAlerts() {
        val login = """<form id="form1"><input name="TextBox1" /><input type="password" name="TextBox2" /></form>"""
        assertTrue(LibraryPageParser.isLoginPage(login))
        assertFalse(LibraryPageParser.isLoginPage("""<form id="aspnetForm"><input name="__VIEWSTATE" /></form>"""))
        assertTrue(LibraryPageParser.isLoginPage("<html><body>我的图书馆登录</body></html>"))

        val success = """<html><script>alert('续借成功！');window.location.href='Borrowing.aspx';</script></html>"""
        assertEquals("续借成功！", LibraryPageParser.parseAlert(success))
        val failure = """<script>alert("续借失败：\n超过可续借次数");</script>"""
        assertEquals("续借失败：\n超过可续借次数", LibraryPageParser.parseAlert(failure))
        assertEquals("", LibraryPageParser.parseAlert("<html><body>ok</body></html>"))
    }

    @Test
    fun collectsAspNetFormFieldsWithoutSubmittingButtons() {
        val html = """
            <form id="aspnetForm" action="Borrowing.aspx" method="post">
              <input type="hidden" name="__VIEWSTATE" value="state-value" />
              <input type="hidden" name="__EVENTVALIDATION" value="event-value" />
              <input type="checkbox" name="row1" value="v1" checked="checked" />
              <input type="checkbox" name="row2" value="v2" />
              <input type="checkbox" name="row3" checked="checked" />
              <input type="submit" name="ctl00${'$'}ContentPlaceHolder1${'$'}XuJieBt" value="续借" />
              <input type="image" name="SearchButton" src="search.gif" />
              <select name="ListPageCount"><option value="10">10</option><option value="20" selected="selected">20</option></select>
              <textarea name="remark">hello</textarea>
            </form>
        """.trimIndent()

        val fields = LibraryPageParser.formFields(html)

        assertEquals("state-value", fields["__VIEWSTATE"])
        assertEquals("event-value", fields["__EVENTVALIDATION"])
        assertEquals("v1", fields["row1"])
        assertEquals("on", fields["row3"])
        assertEquals("20", fields["ListPageCount"])
        assertEquals("hello", fields["remark"])
        assertFalse(fields.containsKey("row2"))
        assertFalse(fields.containsKey("ctl00${'$'}ContentPlaceHolder1${'$'}XuJieBt"))
        assertFalse(fields.containsKey("SearchButton"))
    }

    @Test
    fun parseLoansThrowsReadableErrorWhenGridMissing() {
        val error = runCatching { LibraryPageParser.parseLoans("<html><body>changed</body></html>") }.exceptionOrNull()
        assertNotNull(error)
        assertTrue(error is LibraryParseException)
        assertTrue(error?.message.orEmpty().contains("借阅列表"))
    }
}
