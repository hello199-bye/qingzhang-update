package com.xiaoman.ledger.domain

import com.xiaoman.ledger.data.LedgerData

/** 账本实体引用检查：删除账户 / 分类前的占用判断 */
fun isAccountInUse(state: LedgerData, id: String): Boolean =
    state.transactions.any { it.accountId == id || it.toAccountId == id } ||
        state.recurring.any { it.accountId == id } ||
        state.adjustments.any {
            it.accountId == id ||
                it.linkedTransaction?.accountId == id ||
                it.linkedTransaction?.toAccountId == id
        }
