package com.oni3xe.opsync

import com.oni3xe.opsync.data.IcsFiles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class IcsFilesTest {
    @Test fun onlyContentSchemeIsReadable() {
        assertNull(IcsFiles.rejectScheme("content"))
        assertEquals(IcsFiles.ONLY_CONTENT, IcsFiles.rejectScheme("file"))
        assertEquals(IcsFiles.ONLY_CONTENT, IcsFiles.rejectScheme("FILE"))
        assertEquals(IcsFiles.ONLY_CONTENT, IcsFiles.rejectScheme("http"))
        assertEquals(IcsFiles.ONLY_CONTENT, IcsFiles.rejectScheme("android.resource"))
        assertEquals(IcsFiles.ONLY_CONTENT, IcsFiles.rejectScheme(null))
        assertEquals(IcsFiles.ONLY_CONTENT, IcsFiles.rejectScheme(""))
    }
}
