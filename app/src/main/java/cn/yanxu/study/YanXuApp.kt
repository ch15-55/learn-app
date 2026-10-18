package cn.yanxu.study

import android.app.Application
import androidx.room.Room
import cn.yanxu.study.data.*

class YanXuApp : Application() {
    val database by lazy { Room.databaseBuilder(this,StudyDatabase::class.java,"yanxu.db").build() }
    val repository by lazy { Repository(this,database) }
    val phoneGuard by lazy { cn.yanxu.study.guard.PhoneGuard(this) }
}
