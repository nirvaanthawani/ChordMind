package com.nirvaan.chordmind.library

import org.junit.Assert.assertEquals
import org.junit.Test

class SongSearchTest {
    private fun song(name: String) = SavedSong("content://$name", name, 200.0, emptyList(), 0, false, 0, emptyList())
    private val songs = listOf(song("Yellow.mp3"), song("Fix You.mp3"), song("A Sky Full of Stars.m4a"), song("Viva La Vida.mp3"))

    private fun names(query: String) = songs.matching(query).map { it.fileName }

    @Test
    fun aBlankSearchShowsEverySong() {
        assertEquals(4, songs.matching("  ").size)
    }

    @Test
    fun searchIgnoresCaseAndFindsPartsOfNames() {
        assertEquals(listOf("Yellow.mp3"), names("yell"))
        assertEquals(listOf("Fix You.mp3"), names("FIX"))
    }

    @Test
    fun everyWordMustMatchInAnyOrder() {
        assertEquals(listOf("A Sky Full of Stars.m4a"), names("stars sky"))
        assertEquals(emptyList<String>(), names("sky yellow"))
    }

    @Test
    fun theFileExtensionIsNotSearched() {
        assertEquals(emptyList<String>(), names("mp3"))
    }
}
