package com.novapixelstudios.resolve

import java.io.File
import java.net.URLClassLoader
import kotlin.test.assertEquals
import org.junit.Test

class RoutesTest {
    /**
     * An alarm can start the app long before anyone opens it, and then any page can be the first one that is loaded. A list
     * made too early has a hole in it, and the app has no tab bar until it is started again.
     */
    @Test fun `the four tabs are there, whichever page is loaded first`() {
        val places = System.getProperty("java.class.path").split(File.pathSeparator).map { File(it).toURI().toURL() }.toTypedArray()
        for (first in listOf("Today", "Calendar", "Goals", "Insights", "Settings")) URLClassLoader(places, ClassLoader.getSystemClassLoader().parent).use { fresh ->
            Class.forName("com.novapixelstudios.resolve.Route\$$first", true, fresh)
            val route = Class.forName("com.novapixelstudios.resolve.Route", true, fresh).getField("Companion").get(null)
            val tabs = route.javaClass.getMethod("getTabs").invoke(route) as List<*>
            assertEquals("[Today, Calendar, Goals, Insights]", tabs.toString(), "when $first comes first")
        }
    }
}
