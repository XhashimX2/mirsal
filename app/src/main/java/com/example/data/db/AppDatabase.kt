package com.example.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@Database(
    entities = [ChatSessionEntity::class, ChatMessageEntity::class],
    version = 1,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun chatDao(): ChatDao

    companion object {
        const val SESSION_PC_PORTAL = "pc_portal"
        const val SESSION_LOCAL_VAULT = "local_vault"

        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "mirsal_local_db"
                )
                    .addCallback(object : Callback() {
                        override fun onCreate(db: SupportSQLiteDatabase) {
                            super.onCreate(db)
                            CoroutineScope(Dispatchers.IO).launch {
                                INSTANCE?.let { seedDefaultWorkspaces(it.chatDao()) }
                            }
                        }
                    })
                    .build()
                INSTANCE = instance
                instance
            }
        }

        suspend fun seedDefaultWorkspaces(dao: ChatDao) {
            val now = System.currentTimeMillis()
            if (dao.getSessionById(SESSION_PC_PORTAL) == null) {
                dao.upsertSession(
                    ChatSessionEntity(
                        id = SESSION_PC_PORTAL,
                        title = "Local Device Portal",
                        subtitle = "Wi-Fi • Hotspot • USB Cable",
                        transportMode = TransportMode.WIFI,
                        lastMessagePreview = "Enable the local server in Settings to transfer large files offline",
                        lastMessageType = MessageType.TEXT,
                        lastTimestamp = now,
                        unreadCount = 0,
                        isPinned = true
                    )
                )
            }
            if (dao.getSessionById(SESSION_LOCAL_VAULT) == null) {
                dao.upsertSession(
                    ChatSessionEntity(
                        id = SESSION_LOCAL_VAULT,
                        title = "Local Quick Vault",
                        subtitle = "Offline notes & saved files",
                        transportMode = TransportMode.LOCAL,
                        lastMessagePreview = "Keep offline notes, photos, and large files on this device",
                        lastMessageType = MessageType.TEXT,
                        lastTimestamp = now - 1000L,
                        unreadCount = 0,
                        isPinned = true
                    )
                )
            }
        }
    }
}
