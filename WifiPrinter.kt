package com.mobilepos.app

import java.net.InetSocketAddress
import java.net.Socket

object WifiPrinter {
    fun print(ip: String, text: String, port: Int = 9100) {
        require(ip.isNotBlank()) { "أدخل عنوان IP للطابعة" }
        Socket().use { socket ->
            socket.connect(InetSocketAddress(ip, port), 5000)
            val out = socket.getOutputStream()
            out.write(byteArrayOf(0x1B, 0x40))
            out.write(text.toByteArray(Charsets.UTF_8))
            out.write(byteArrayOf(0x1D, 0x56, 0x00))
            out.flush()
        }
    }
}
