package cat.tiquetsdecasa.data

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Les mateixes proves amb Room i SQLite de debò. Necessita les biblioteques d'Android (Gradle les descarrega). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class RepoRoomTest : RepoCases() {
    override fun open(name: String): AppDatabase = Room.databaseBuilder(ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java, "$name.db").addMigrations(*AppDatabase.MIGRATIONS).build()
    override fun close(db: AppDatabase) = db.close()
}
