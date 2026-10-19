package cn.yanxu.study.engine

import cn.yanxu.study.data.backupHoldMessage
import cn.yanxu.study.data.backupPublishAction
import cn.yanxu.study.data.backupWriteFailedMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppReliability1715Test {
    @Test fun unreadableOrOccupiedTargetNamesTheHeldCopyAndStillRefusesTruncation() {
        val unread=backupHoldMessage(-1,"yanxu-backup-1.zip")
        val occupied=backupHoldMessage(8,"yanxu-backup-1.zip")
        assertTrue(unread.contains("读不到") && unread.contains("yanxu-backup-1.zip") && unread.contains("备份页取出"))
        assertTrue(occupied.contains("已有内容") && occupied.contains("没有覆盖"))
        assertFalse(unread.contains("已导出"))
        assertFalse(occupied.contains("已导出"))
        assertTrue(unread.length<=250 && occupied.length<=250)
        assertTrue(backupWriteFailedMessage("yanxu-progress-1.json").contains("没有写完"))
        assertEquals("new-version",backupPublishAction(false,-1,false))
        assertEquals("write-verified",backupPublishAction(false,0,false))
    }
}
