package com.dnavarro.sidequest

import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import com.dnavarro.sidequest.reminders.QuestReminders
import android.app.Application
import android.util.AtomicFile
import com.dnavarro.sidequest.data.Repository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.io.File
import java.time.LocalDate

class SideQuestApp : Application() {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    lateinit var repository: Repository
        private set

    override fun onCreate() {
        super.onCreate()
        repository = Repository(AtomicFile(File(filesDir, "sidequest_state.json")), appScope)
        repository.update { it.rollOverDay(LocalDate.now()).expireOverdue(LocalDate.now()) }
        appScope.launch {
            repository.state
                .map { it.nextReminderDay(LocalDate.now()) }
                .distinctUntilChanged()
                .collect { QuestReminders.schedule(this@SideQuestApp, repository.state.value) }
        }
    }
}
