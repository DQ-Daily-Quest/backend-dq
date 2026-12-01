package com.dq.backend.global.tx

import org.springframework.transaction.support.TransactionSynchronization
import org.springframework.transaction.support.TransactionSynchronizationManager

/**
 * 트랜잭션이 확정된 뒤에 실행한다 (저장이 취소됐는데 파일만 지워지는 일 방지). 트랜잭션 밖이면 바로 실행한다.
 */
fun runAfterCommit(action: () -> Unit) {
    if (TransactionSynchronizationManager.isSynchronizationActive()) {
        TransactionSynchronizationManager.registerSynchronization(object : TransactionSynchronization {
            override fun afterCommit() = action()
        })
    } else {
        action()
    }
}
