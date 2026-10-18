package cn.yanxu.study.data

import java.io.ByteArrayOutputStream
import java.io.InputStream

// InputStream.readNBytes is unavailable on older supported Android releases.
fun InputStream.readBounded(limit: Int): ByteArray {
    val output=ByteArrayOutputStream()
    val buffer=ByteArray(16384)
    while(output.size()<limit) {
        val count=read(buffer,0,minOf(buffer.size,limit-output.size()))
        if(count<0)break
        output.write(buffer,0,count)
    }
    return output.toByteArray()
}
