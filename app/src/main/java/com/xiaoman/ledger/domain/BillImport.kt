package com.xiaoman.ledger.domain

import com.xiaoman.ledger.data.Account
import com.xiaoman.ledger.data.Category
import com.xiaoman.ledger.data.LedgerData
import com.xiaoman.ledger.data.Transaction
import kotlinx.serialization.Serializable
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

/** 微信 / 支付宝账单导入（对应旧版 billImport.ts + xlsx.ts / zip.ts） */
@Serializable
data class BillRule(
    val id: String = "",
    val type: String = "expense",
    val keywords: List<String> = emptyList(),
    val category: String = "",
)

object BillImport {
    const val MAX_RULES = 40
    const val MAX_KEYWORDS = 12

    // 热点路径（逐行/逐单元格解析）用到的正则全部预编译，避免导入大账单时反复构造
    private val RE_HEADER_BRACKETS = Regex("[（(][^）)]*[）)]")
    private val RE_HEADER_SPACE = Regex("[\\s:：]")
    private val RE_WHITESPACE = Regex("\\s")
    private val RE_NOTE_PREFIX = Regex("^(?:转账备注|收款方备注|付款方备注|商户备注|备注)\\s*[:：]\\s*")
    private val RE_ORDER_NO = Regex("[（(]?\\s*(?:订单号|商户单号|交易单号|支付单号|商家订单号|交易订单号|退款单号)\\s*[:：]?\\s*[A-Za-z0-9_-]{8,}\\s*[)）]?")
    private val RE_LONG_ALNUM = Regex("[A-Za-z0-9]{20,}")
    private val RE_LONG_DIGITS = Regex("\\d{14,}")
    private val RE_EMPTY_BRACKETS = Regex("[（(]\\s*[)）]")
    private val RE_TRAILING_SEP = Regex("[\\s\\-_·,，;；:：/|]+$")
    private val RE_DASH_LINE = Regex("^-{3,}")
    private val RE_EMDASH_LINE = Regex("^[—─-]{3,}")
    private val RE_TOTAL_LINE = Regex("^共\\s*\\d+\\s*笔")
    private val RE_CLOSED_STATUS = Regex("交易关闭|已关闭|已撤销|已取消|支付失败|交易失败|未支付|待付款")
    private val RE_ENTITY_HEX = Regex("&#x([0-9a-fA-F]+);")
    private val RE_ENTITY_DEC = Regex("&#(\\d+);")
    private val RE_RPH = Regex("<rPh[\\s\\S]*?</rPh>")
    private val RE_T_TAG = Regex("<t(?:\\s[^>]*)?>([\\s\\S]*?)</t>")
    private val RE_SI = Regex("<si(?:\\s[^>]*)?>([\\s\\S]*?)</si>")
    private val RE_NUM_FMT = Regex("<numFmt\\b([^>]*?)/>")
    private val RE_NUM_FMT_ID = Regex("numFmtId=\"(\\d+)\"")
    private val RE_FORMAT_CODE = Regex("formatCode=\"([^\"]*)\"")
    private val RE_DATE_CODE = Regex("[ydhs]", RegexOption.IGNORE_CASE)
    private val RE_CELL_XFS = Regex("<cellXfs[^>]*>([\\s\\S]*?)</cellXfs>")
    private val RE_XF = Regex("<xf\\b([^>]*?)/?>")
    private val RE_ROW = Regex("<row\\b[^>]*>([\\s\\S]*?)</row>")
    private val RE_CELL = Regex("<c\\b([^>]*?)(?:/>|>([\\s\\S]*?)</c>)")
    private val RE_REF = Regex("r=\"([A-Z]+)")
    private val RE_TYPE_ATTR = Regex("t=\"([^\"]*)\"")
    private val RE_STYLE_ATTR = Regex("s=\"(\\d+)\"")
    private val RE_VALUE_TAG = Regex("<v>([\\s\\S]*?)</v>")
    private val RE_SHEET_NAME = Regex("^xl/worksheets/sheet\\d+\\.xml$")

    val DEFAULT_RULES = listOf(
        BillRule("rule-food", "expense", listOf("美团", "饿了么", "外卖", "餐厅", "饭店", "火锅", "烧烤", "食堂", "咖啡", "星巴克", "瑞幸", "蜜雪冰城", "肯德基", "麦当劳", "海底捞", "餐饮美食", "餐饮", "面馆", "小吃", "奶茶", "快餐"), "餐饮"),
        BillRule("rule-transport", "expense", listOf("滴滴", "高德打车", "地铁", "公交", "打车", "出行", "12306", "铁路", "机票", "航空", "加油", "停车", "共享单车", "哈啰", "青桔", "交通出行", "充电桩", "电动车充电"), "交通"),
        BillRule("rule-shopping", "expense", listOf("淘宝", "天猫", "京东", "拼多多", "超市", "便利店", "盒马", "山姆", "沃尔玛", "永辉", "罗森", "全家", "屈臣氏", "优衣库", "日用百货", "服饰装扮", "抖音", "电商", "售货机"), "购物"),
        BillRule("rule-home", "expense", listOf("房租", "物业", "水电", "燃气", "电费", "水费", "宽带", "自如", "贝壳", "租房", "住房物业"), "居住"),
        BillRule("rule-fun", "expense", listOf("电影", "影城", "猫眼", "淘票票", "游戏", "KTV", "演唱会", "爱奇艺", "腾讯视频", "哔哩哔哩", "网易云音乐", "旅游", "景区", "酒店", "民宿", "文化休闲"), "娱乐"),
        BillRule("rule-health", "expense", listOf("医院", "药房", "药店", "诊所", "医疗", "体检", "牙科", "医疗健康"), "医疗"),
        BillRule("rule-learn", "expense", listOf("书店", "图书", "教育", "课程", "学费", "培训", "文具", "得到", "考试", "教育学习"), "学习"),
        BillRule("rule-phone", "expense", listOf("话费", "流量", "中国移动", "中国联通", "中国电信", "通讯", "广电"), "通讯"),
        BillRule("rule-gift", "expense", listOf("红包", "礼金", "礼物", "婚礼", "慰问"), "人情"),
        BillRule("rule-salary", "income", listOf("工资", "薪资", "薪水", "代发", "劳务报酬"), "工资"),
        BillRule("rule-bonus", "income", listOf("奖金", "绩效", "年终奖", "奖励"), "奖金"),
        BillRule("rule-invest", "income", listOf("利息", "收益", "理财", "基金", "分红"), "理财"),
        BillRule("rule-side", "income", listOf("兼职", "稿费", "外包", "劳务"), "兼职"),
        BillRule("rule-redpacket", "income", listOf("红包", "礼金"), "红包"),
        BillRule("rule-refund", "income", listOf("退款", "退回", "报销"), "其他收入"),
    )

    data class Row(
        val date: String,
        val type: String,
        val amount: Long,
        val note: String,
        val searchText: String,
        val externalId: String?,
        val paymentMethod: String,
        /** 交易对方（商户）名称，仅用于导入后疑似退款匹配 */
        val merchant: String = "",
    )

    /** 导入后检测到的疑似退款配对：同商户、7 天内、收入金额不超过支出 */
    data class RefundCandidate(
        val expenseId: String,
        val incomeId: String,
        val merchant: String = "",
        val gapDays: Int = 0,
    ) {
        val key: String get() = "$expenseId|$incomeId"
    }

    data class ParseResult(
        val source: String, // wechat | alipay
        val rows: List<Row> = emptyList(),
        val totalRows: Int = 0,
        val skipped: Int = 0,
        val nonFlow: Int = 0,
        val closed: Int = 0,
        val invalid: Int = 0,
        val errors: List<String> = emptyList(),
        val paymentMethods: List<String> = emptyList(),
        val dateFrom: String? = null,
        val dateTo: String? = null,
    )

    data class Build(
        val transactions: List<Transaction> = emptyList(),
        val newAccounts: List<Account> = emptyList(),
        val newCategories: List<Category> = emptyList(),
        val duplicates: Int = 0,
        val skipped: Int = 0,
        val errors: List<String> = emptyList(),
        val categoryCounts: List<Pair<String, Int>> = emptyList(),
        val suspectedRefunds: List<RefundCandidate> = emptyList(),
    )

    private fun normalizeKeywordList(value: List<String>): List<String> {
        val seen = HashSet<String>()
        val list = ArrayList<String>()
        for (item in value) {
            val keyword = item.trim().take(30)
            if (keyword.isEmpty() || !seen.add(keyword)) continue
            list.add(keyword)
            if (list.size >= MAX_KEYWORDS) break
        }
        return list
    }

    fun normalizeRules(rules: List<BillRule>?): List<BillRule> {
        if (rules == null) return DEFAULT_RULES
        val out = ArrayList<BillRule>()
        for (raw in rules) {
            val type = raw.type.takeIf { it == "income" || it == "expense" } ?: continue
            val category = raw.category.trim().take(12)
            val keywords = normalizeKeywordList(raw.keywords)
            if (category.isEmpty() || keywords.isEmpty()) continue
            out.add(BillRule(raw.id.ifBlank { Ids.new("rule") }, type, keywords, category))
            if (out.size >= MAX_RULES) break
        }
        return out
    }

    private fun normalizeHeader(value: String): String =
        value.removePrefix("\uFEFF").trim().lowercase()
            .replace(RE_HEADER_BRACKETS, "")
            .replace(RE_HEADER_SPACE, "")

    private val FIELD_ALIASES: Map<String, List<String>> = mapOf(
        "date" to listOf("交易时间", "交易日期", "日期", "时间", "date", "time"),
        "type" to listOf("收/支", "收支", "类型", "收支类型", "type"),
        "amount" to listOf("金额", "交易金额", "amount"),
        "counterparty" to listOf("交易对方", "对方", "商户名称", "商户", "merchant"),
        "description" to listOf("商品", "商品说明", "商品名称", "说明", "description"),
        "note" to listOf("备注", "memo", "remark", "note"),
        "payMethod" to listOf("支付方式", "收/付款方式", "收付款方式", "付款方式", "账户", "account"),
        "status" to listOf("当前状态", "交易状态", "状态", "status"),
        "externalId" to listOf("交易单号", "交易订单号", "订单号", "交易号", "流水号", "externalid", "transactionid"),
        "category" to listOf("交易分类", "分类", "类别", "category"),
    )

    private fun findField(headers: List<String>, field: String): Int {
        val normalized = headers.map { normalizeHeader(it) }
        for (alias in FIELD_ALIASES[field].orEmpty()) {
            val target = normalizeHeader(alias)
            val index = normalized.indexOfFirst { it == target }
            if (index >= 0) return index
        }
        return -1
    }

    private fun detectSource(headers: List<String>): String? {
        val set = headers.map { normalizeHeader(it) }.toSet()
        if ("交易订单号" in set || "商品说明" in set || "收/付款方式" in set) return "alipay"
        if ("交易单号" in set || "当前状态" in set || "商品" in set) return "wechat"
        return null
    }

    private fun normalizeType(value: String): String? {
        val text = value.replace(RE_WHITESPACE, "")
        return when (text) {
            "支出", "支", "付款" -> "expense"
            "收入", "收", "收款" -> "income"
            else -> null
        }
    }

    private val PLACEHOLDERS = setOf("/", "／", "-", "—", "无")
    private val MECHANICAL = setOf(
        "转账", "微信转账", "微信红包", "红包", "二维码收款", "收款", "付款",
        "扫码付款", "微信支付", "商户消费", "消费",
    )

    private fun cleanNotePart(part: String): String {
        var value = part.trim()
            .replace(RE_NOTE_PREFIX, "")
        if (value.isEmpty() || value in MECHANICAL) return ""
        value = value
            .replace(RE_ORDER_NO, "")
            .replace(RE_LONG_ALNUM, "")
            .replace(RE_LONG_DIGITS, "")
            .replace(RE_EMPTY_BRACKETS, "")
            .trim()
        return value.replace(RE_TRAILING_SEP, "").trim()
    }

    private fun joinNote(vararg parts: String): String {
        val seen = HashSet<String>()
        val values = ArrayList<String>()
        for (part in parts) {
            val value = cleanNotePart(part)
            if (value.isEmpty() || value in PLACEHOLDERS || !seen.add(value)) continue
            values.add(value)
        }
        return values.joinToString(" · ").take(120)
    }

    fun parseRows(rows: List<List<String>>): ParseResult? {
        var headerIndex = -1
        var header: List<String> = emptyList()
        var source: String? = null
        for (i in 0 until minOf(rows.size, 80)) {
            val candidate = rows[i]
            if (candidate.size < 4) continue
            val detected = detectSource(candidate) ?: continue
            if (findField(candidate, "date") < 0 || findField(candidate, "type") < 0 || findField(candidate, "amount") < 0) continue
            headerIndex = i
            header = candidate
            source = detected
            break
        }
        if (source == null || headerIndex < 0) return null

        val dateIndex = findField(header, "date")
        val typeIndex = findField(header, "type")
        val amountIndex = findField(header, "amount")
        val counterpartyIndex = findField(header, "counterparty")
        val descriptionIndex = findField(header, "description")
        val noteIndex = findField(header, "note")
        val payMethodIndex = findField(header, "payMethod")
        val statusIndex = findField(header, "status")
        val externalIdIndex = findField(header, "externalId")
        val categoryIndex = findField(header, "category")

        val out = ArrayList<Row>()
        val errors = ArrayList<String>()
        val methods = LinkedHashSet<String>()
        var totalRows = 0
        var skipped = 0
        var nonFlow = 0
        var closed = 0
        var invalid = 0
        var dateFrom: String? = null
        var dateTo: String? = null
        val body = rows.drop(headerIndex + 1)
        totalRows = body.size

        body.forEachIndexed { idx, cells ->
            val line = headerIndex + idx + 2
            fun cell(index: Int): String = if (index >= 0) cells.getOrNull(index)?.trim() ?: "" else ""
            fun fail(message: String) {
                if (errors.size < 8) errors.add("第 $line 行：$message")
                skipped += 1
                invalid += 1
            }
            val nonEmpty = cells.map { it.trim() }.filter { it.isNotEmpty() }
            val firstCell = nonEmpty.firstOrNull() ?: ""
            if (nonEmpty.size < 2 || RE_DASH_LINE.containsMatchIn(firstCell) ||
                RE_EMDASH_LINE.containsMatchIn(firstCell) || RE_TOTAL_LINE.containsMatchIn(firstCell)
            ) {
                totalRows -= 1
                return@forEachIndexed
            }
            val type = normalizeType(cell(typeIndex))
            if (type == null) {
                skipped += 1
                nonFlow += 1
                return@forEachIndexed
            }
            val date = Dates.normalizeDateInput(cell(dateIndex))
            if (date == null) {
                fail("日期「${cell(dateIndex)}」无法识别")
                return@forEachIndexed
            }
            val amountText = cell(amountIndex).removePrefix("+").removeSuffix("元")
            val amount = Money.parseAmountToCents(amountText)
            if (amount == null || amount == 0L) {
                fail("金额「${cell(amountIndex)}」无效")
                return@forEachIndexed
            }
            val status = cell(statusIndex)
            if (RE_CLOSED_STATUS.containsMatchIn(status)) {
                skipped += 1
                closed += 1
                return@forEachIndexed
            }
            val counterparty = cell(counterpartyIndex)
            val description = cell(descriptionIndex)
            val categoryHint = cell(categoryIndex)
            val noteText = cell(noteIndex)
            val note = joinNote(counterparty, description, noteText).ifEmpty { categoryHint }.ifEmpty {
                if (source == "wechat") "微信账单" else "支付宝账单"
            }
            val rawMethod = cell(payMethodIndex)
            val hasMethod = rawMethod.isNotEmpty() && rawMethod !in PLACEHOLDERS
            val paymentMethod = if (hasMethod) rawMethod else if (source == "wechat") "微信" else "支付宝"
            val externalId = cell(externalIdIndex).trimStart('\'').trim().ifEmpty { null }
            if (hasMethod) methods.add(rawMethod)
            val merchant = counterparty.trim().ifEmpty { description.trim() }.ifEmpty { categoryHint.trim() }.ifEmpty { noteText.trim() }
            out.add(
                Row(
                    date = date, type = type, amount = Math.abs(amount), note = note,
                    searchText = listOf(counterparty, description, categoryHint, noteText).filter { it.isNotBlank() }.joinToString(" "),
                    externalId = externalId, paymentMethod = paymentMethod, merchant = merchant,
                ),
            )
            if (dateFrom == null || date < dateFrom) dateFrom = date
            if (dateTo == null || date > dateTo) dateTo = date
        }
        return ParseResult(source, out, totalRows, skipped, nonFlow, closed, invalid, errors, methods.toList(), dateFrom, dateTo)
    }

    fun parseCsv(text: String): ParseResult? = parseRows(CsvIo.parseRows(text))

    fun matchCategory(type: String, searchText: String, rules: List<BillRule>): String? {
        val haystack = searchText.lowercase()
        if (haystack.isEmpty()) return null
        var bestLength = -1
        var bestCategory: String? = null
        for (rule in rules) {
            if (rule.type != type) continue
            for (keyword in rule.keywords) {
                val needle = keyword.lowercase()
                if (needle.isEmpty() || !haystack.contains(needle)) continue
                if (needle.length > bestLength) {
                    bestLength = needle.length
                    bestCategory = rule.category
                }
            }
        }
        return bestCategory
    }

    /**
     * @param accountChoice null/"" 自动按来源匹配（微信/支付宝，找不到则新建）；
     *                      已有账户 id 记入该账户；"new" 强制新建来源默认账户
     */
    fun build(
        parsed: ParseResult,
        data: LedgerData,
        rules: List<BillRule>,
        baseTime: Long = System.currentTimeMillis(),
        accountChoice: String? = null,
    ): Build {
        val defaultName = if (parsed.source == "wechat") "微信" else "支付宝"
        val existingAccount = when (accountChoice) {
            "new" -> null
            null, "" -> data.accounts.find { it.name.trim() == defaultName }
            else -> data.accounts.find { it.id == accountChoice }
        }
        val newAccounts = ArrayList<Account>()
        val account = existingAccount ?: Account(
            id = Ids.new("acc"), name = defaultName,
            kind = if (parsed.source == "wechat") "wechat" else "alipay",
            initialBalance = 0, createdAt = baseTime,
        ).also { newAccounts.add(it) }

        // 已关联为退款的收入已移出 transactions（保存在 adjustment.linkedTransaction 中），
        // 去重时也要算作已存在，避免同一份账单重复导入时把已合并的退款再导一遍。
        val linkedIncomes = data.adjustments.mapNotNull { it.linkedTransaction }
        val existingExternalIds = data.transactions.mapNotNull { it.externalId }.toSet() +
            linkedIncomes.mapNotNull { it.externalId }
        fun fingerprint(row: Row) = "${row.date}|${row.type}|${row.amount}|${row.note.trim().lowercase()}"
        val existingFingerprints = data.transactions.map { "${it.date}|${it.type}|${it.amount}|${it.note.trim().lowercase()}" }.toSet() +
            linkedIncomes.map { "${it.date}|${it.type}|${it.amount}|${it.note.trim().lowercase()}" }
        val batchExternalIds = HashSet<String>()
        val batchFingerprints = HashSet<String>()
        val categoryMap = HashMap<String, Category>()
        data.categories.forEach { categoryMap["${it.type}|${it.name}"] = it }
        val newCategories = ArrayList<Category>()
        val palette = Meta.CATEGORY_COLORS
        val counts = LinkedHashMap<String, Int>()
        val transactions = ArrayList<Transaction>()
        val merchantByTx = HashMap<String, String>()
        var duplicates = 0

        fun ensureCategory(type: String, name: String): Category {
            val key = "$type|$name"
            categoryMap[key]?.let { return it }
            val category = Category(
                id = Ids.new("cat"), name = name.take(12), emoji = if (type == "expense") "🧾" else "💰",
                type = type, color = palette[newCategories.size % palette.size], createdAt = baseTime,
            )
            categoryMap[key] = category
            newCategories.add(category)
            return category
        }

        for (row in parsed.rows) {
            if (row.externalId != null) {
                if (row.externalId in existingExternalIds || !batchExternalIds.add(row.externalId)) {
                    duplicates += 1
                    continue
                }
            } else {
                val key = fingerprint(row)
                if (key in existingFingerprints || !batchFingerprints.add(key)) {
                    duplicates += 1
                    continue
                }
            }
            val matched = matchCategory(row.type, row.searchText, rules)
                ?: if (row.type == "expense") "其他" else "其他收入"
            val category = ensureCategory(row.type, matched)
            val countKey = "${row.type}|${category.name}"
            counts[countKey] = (counts[countKey] ?: 0) + 1
            val txId = Ids.new("tx")
            merchantByTx[txId] = row.merchant
            transactions.add(
                Transaction(
                    id = txId, type = row.type, amount = row.amount, date = row.date,
                    categoryId = category.id, accountId = account.id, note = row.note.take(120),
                    createdAt = baseTime + transactions.size, externalId = row.externalId,
                ),
            )
        }
        return Build(
            transactions = transactions,
            newAccounts = newAccounts,
            newCategories = newCategories,
            duplicates = duplicates,
            skipped = parsed.skipped,
            errors = parsed.errors,
            categoryCounts = counts.entries.sortedByDescending { it.value }.map { it.key.substringAfter("|") to it.value },
            suspectedRefunds = detectRefundPairs(data, transactions, merchantByTx),
        )
    }

    private fun merchantKey(text: String): String =
        text.trim().lowercase().replace(RE_WHITESPACE, "")

    /**
     * 导入后检测疑似退款：同一商户、日期相差不超过 7 天，同一笔支出可分次退款（多笔收入合计 <= 支出剩余可退金额）。
     * 同批导入的支出 / 收入优先配对；也兼顾账单里只有退款、对应支出已在账本里的情况（按备注包含商户名匹配）。
     */
    private fun detectRefundPairs(
        data: LedgerData,
        created: List<Transaction>,
        merchantByTx: Map<String, String>,
    ): List<RefundCandidate> {
        val newExpenses = created.filter { it.type == "expense" }
        val newIncomes = created.filter { it.type == "income" }
        if (newIncomes.isEmpty()) return emptyList()
        val capacityCache = HashMap<String, Long>()
        fun capacityOf(exp: Transaction): Long = capacityCache.getOrPut(exp.id) {
            val offset = data.adjustments
                .filter { it.transactionId == exp.id }
                .sumOf { maxOf(0L, it.receivedAmount) }
            (exp.amount - offset).coerceIn(0L, exp.amount)
        }
        val pairs = ArrayList<Triple<Int, Transaction, Transaction>>()
        for (inc in newIncomes) {
            val merchant = merchantByTx[inc.id]?.trim().orEmpty()
            val key = merchantKey(merchant)
            if (key.isEmpty()) continue
            val incDay = Dates.dayNumber(inc.date)
            for (exp in newExpenses) {
                if (inc.amount > capacityOf(exp)) continue
                if (merchantKey(merchantByTx[exp.id].orEmpty()) != key) continue
                val gap = kotlin.math.abs(incDay - Dates.dayNumber(exp.date)).toInt()
                if (gap <= 7) pairs.add(Triple(gap, exp, inc))
            }
            if (key.length >= 2) {
                for (exp in data.transactions) {
                    if (exp.type != "expense" || inc.amount > capacityOf(exp)) continue
                    if (!merchantKey(exp.note).contains(key)) continue
                    val gap = kotlin.math.abs(incDay - Dates.dayNumber(exp.date)).toInt()
                    if (gap <= 7) pairs.add(Triple(gap + 100, exp, inc))
                }
            }
        }
        if (pairs.isEmpty()) return emptyList()
        pairs.sortWith(compareBy({ it.first }, { it.second.date }, { it.third.date }))
        // 每笔收入只能关联一次；同一笔支出可以分次退款，累计不超过剩余可退金额
        val usedInc = HashSet<String>()
        val matchedAmount = HashMap<String, Long>()
        val out = ArrayList<RefundCandidate>()
        for ((score, exp, inc) in pairs) {
            if (inc.id in usedInc) continue
            val matched = matchedAmount[exp.id] ?: 0L
            if (matched + inc.amount > capacityOf(exp)) continue
            matchedAmount[exp.id] = matched + inc.amount
            usedInc.add(inc.id)
            val gap = kotlin.math.abs(Dates.dayNumber(inc.date) - Dates.dayNumber(exp.date)).toInt()
            out.add(RefundCandidate(exp.id, inc.id, merchantByTx[inc.id]?.trim().orEmpty(), gap))
        }
        return out
    }

    // ---------------- XLSX ----------------

    private val BUILTIN_DATE_FORMATS = setOf(14, 15, 16, 17, 18, 19, 20, 21, 22, 45, 46, 47)

    private fun decodeXmlEntities(text: String): String = text
        .replace(RE_ENTITY_HEX) { m -> String(Character.toChars(m.groupValues[1].toInt(16))) }
        .replace(RE_ENTITY_DEC) { m -> String(Character.toChars(m.groupValues[1].toInt())) }
        .replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&")

    private fun collectText(xml: String): String {
        val withoutPhonetic = xml.replace(RE_RPH, "")
        val sb = StringBuilder()
        RE_T_TAG.findAll(withoutPhonetic).forEach { sb.append(it.groupValues[1]) }
        return decodeXmlEntities(sb.toString())
    }

    private fun parseSharedStrings(xml: String?): List<String> {
        if (xml == null) return emptyList()
        return RE_SI.findAll(xml).map { collectText(it.groupValues[1]) }.toList()
    }

    private fun parseDateStyles(stylesXml: String?): Set<Int> {
        val dateStyles = HashSet<Int>()
        if (stylesXml == null) return dateStyles
        val dateIds = BUILTIN_DATE_FORMATS.toMutableSet()
        RE_NUM_FMT.findAll(stylesXml).forEach { match ->
            val attrs = match.groupValues[1]
            val id = RE_NUM_FMT_ID.find(attrs)?.groupValues?.get(1)?.toIntOrNull() ?: return@forEach
            val code = RE_FORMAT_CODE.find(attrs)?.groupValues?.get(1) ?: ""
            if (RE_DATE_CODE.containsMatchIn(code)) dateIds.add(id)
        }
        val block = RE_CELL_XFS.find(stylesXml)?.groupValues?.get(1) ?: ""
        var index = 0
        RE_XF.findAll(block).forEach { match ->
            val numFmtId = RE_NUM_FMT_ID.find(match.groupValues[1])?.groupValues?.get(1)?.toIntOrNull() ?: 0
            if (numFmtId in dateIds) dateStyles.add(index)
            index += 1
        }
        return dateStyles
    }

    private fun excelSerialToDateTime(serial: Double): String {
        val cal = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"))
        cal.timeInMillis = -2209161600000L + Math.round(serial * 86_400_000.0) // 1899-12-30T00:00:00Z
        return "%04d-%02d-%02d %02d:%02d:%02d".format(
            cal.get(java.util.Calendar.YEAR), cal.get(java.util.Calendar.MONTH) + 1, cal.get(java.util.Calendar.DAY_OF_MONTH),
            cal.get(java.util.Calendar.HOUR_OF_DAY), cal.get(java.util.Calendar.MINUTE), cal.get(java.util.Calendar.SECOND),
        )
    }

    private fun columnIndex(letters: String): Int {
        var index = 0
        for (ch in letters) index = index * 26 + (ch.code - 64)
        return index - 1
    }

    private fun parseSheetRows(xml: String, shared: List<String>, dateStyles: Set<Int>): List<List<String>> {
        val rows = ArrayList<List<String>>()
        RE_ROW.findAll(xml).forEach { rowMatch ->
            val cells = ArrayList<String>()
            var nextColumn = 0
            RE_CELL.findAll(rowMatch.groupValues[1]).forEach { cellMatch ->
                val attrs = cellMatch.groupValues[1]
                val content = cellMatch.groupValues[2]
                val ref = RE_REF.find(attrs)?.groupValues?.get(1)
                val column = if (ref != null) columnIndex(ref) else nextColumn
                nextColumn = column + 1
                val type = RE_TYPE_ATTR.find(attrs)?.groupValues?.get(1) ?: ""
                val style = RE_STYLE_ATTR.find(attrs)?.groupValues?.get(1)?.toIntOrNull() ?: -1
                val raw = RE_VALUE_TAG.find(content)?.groupValues?.get(1) ?: ""
                val value = when (type) {
                    "s" -> shared.getOrNull(raw.toIntOrNull() ?: -1) ?: ""
                    "inlineStr" -> collectText(content)
                    "str" -> decodeXmlEntities(raw)
                    "b" -> if (raw == "1") "TRUE" else "FALSE"
                    else -> if (raw.isNotEmpty()) {
                        val numeric = raw.toDoubleOrNull()
                        if (numeric != null && style in dateStyles) excelSerialToDateTime(numeric) else raw
                    } else ""
                }
                while (cells.size < column) cells.add("")
                if (cells.size == column) cells.add(value) else cells[column] = value
            }
            while (cells.isNotEmpty() && cells.last() == "") cells.removeAt(cells.size - 1)
            if (cells.isNotEmpty()) rows.add(cells)
        }
        return rows
    }

    private fun readZipTextEntries(bytes: ByteArray): Map<String, String> {
        val entries = LinkedHashMap<String, String>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.isDirectory) continue
                val name = entry.name
                if (name == "xl/sharedStrings.xml" || name == "xl/styles.xml" || name.startsWith("xl/worksheets/sheet")) {
                    val out = ByteArrayOutputStream()
                    zip.copyTo(out)
                    entries[name] = out.toString("UTF-8")
                }
            }
        }
        return entries
    }

    fun readXlsxRows(bytes: ByteArray): List<List<String>> {
        val entries = readZipTextEntries(bytes)
        val shared = parseSharedStrings(entries["xl/sharedStrings.xml"])
        val dateStyles = parseDateStyles(entries["xl/styles.xml"])
        var fallback: List<List<String>> = emptyList()
        for ((name, xml) in entries) {
            if (!RE_SHEET_NAME.matches(name)) continue
            val rows = parseSheetRows(xml, shared, dateStyles)
            if (rows.any { it.contains("收/支") || it.contains("收/付款方式") }) return rows
            if (rows.size > fallback.size) fallback = rows
        }
        return fallback
    }
}
