package cn.yanxu.study.data

import androidx.room.withTransaction
import cn.yanxu.study.engine.ExamBasket
import cn.yanxu.study.engine.examBaskets
import java.util.UUID

fun examBasketId() = "basket:${UUID.randomUUID().toString().take(8)}"

suspend fun Repository.saveExamBasket(basket: ExamBasket) = db.withTransaction {
    require(basket.minutes in 5..120) { "篮子时长请在 5–120 分钟" }
    require(basket.wrongIds.isNotEmpty()) { "篮子至少要有 1 道已有错题" }
    val s = snapshot()
    val valid = basket.wrongIds.filter { id -> s.wrong.any { it.id == id } }.distinct()
    require(valid.isNotEmpty()) { "这些错题已经不在记录里，请重新选" }
    val kept = s.examBaskets().filterNot { it.id == basket.id }
    putRecord("exam-baskets", (kept + basket.copy(wrongIds = valid)).takeLast(30))
    appendOperation("exam-basket", basket.id, "保存 ${valid.size} 题 · ${basket.minutes} 分钟")
    Unit
}

suspend fun Repository.deleteExamBasket(id: String) = db.withTransaction {
    val s = snapshot()
    putRecord("exam-baskets", s.examBaskets().filterNot { it.id == id })
    appendOperation("exam-basket-delete", id, "删除篮子，不改错题和任务")
    Unit
}
