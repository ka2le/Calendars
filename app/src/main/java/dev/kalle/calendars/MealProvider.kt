package dev.kalle.calendars

import android.content.*
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.net.Uri
import android.os.Binder
import android.os.Process
import java.time.ZoneId
import java.util.UUID

val mealsUri: Uri get() = Uri.parse("content://dev.kalle.calendars.meals/v1/items")
private val fields = arrayOf("id", "recipeId", "title", "slot", "startMs", "endMs", "zone")

data class Meal(val id: String, val recipeId: String, val title: String, val slot: String,
                val start: Long, val end: Long, val zone: String) {
    fun values() = ContentValues().apply {
        put("id", id)
        put("recipeId", recipeId)
        put("title", title)
        put("slot", slot)
        put("startMs", start)
        put("endMs", end)
        put("zone", zone)
    }
}

/** Local scheduled events. Food can see and modify linked occurrences only. */
class MealProvider : ContentProvider() {
    private lateinit var db: SQLiteOpenHelper

    override fun onCreate(): Boolean {
        db = object : SQLiteOpenHelper(context!!, "meals.db", null, 1) {
            override fun onCreate(db: SQLiteDatabase) {
                db.execSQL("""CREATE TABLE meals(id TEXT PRIMARY KEY, recipeId TEXT NOT NULL,
                    title TEXT NOT NULL, slot TEXT NOT NULL, startMs INTEGER NOT NULL,
                    endMs INTEGER NOT NULL, zone TEXT NOT NULL, UNIQUE(recipeId,slot,startMs))""")
            }
            override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }
        return true
    }

    private fun internalCaller(): Boolean {
        val uid = Binder.getCallingUid()
        if (uid == Process.myUid()) return true
        val pm = context!!.packageManager
        if (callingPackage != Peer.Food.pkg || pm.getPackagesForUid(uid)?.singleOrNull() != Peer.Food.pkg ||
            !Peer.Food.trusted(pm)) throw SecurityException("Food only")
        return false
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?,
                       selectionArgs: Array<out String>?, sortOrder: String?): Cursor {
        val local = internalCaller()
        require(uri == mealsUri && selection == null && sortOrder == null)
        require(projection == null || projection.all { it in fields })
        return db.readableDatabase.query("meals", projection ?: fields, if (local) null else "recipeId <> ''",
            null, null, null, "startMs").apply { setNotificationUri(context!!.contentResolver, mealsUri) }
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri {
        val local = internalCaller()
        require(uri == mealsUri && values != null && values.keySet() == fields.toSet())
        val id = values.getAsString("id")
        require(UUID.fromString(id).toString() == id)
        val recipe = values.getAsString("recipeId")
        require(local || recipe.isNotBlank())
        require(values.getAsString("title").isNotBlank() && values.getAsString("slot") in setOf("lunch", "dinner"))
        require(values.getAsLong("startMs") < values.getAsLong("endMs"))
        ZoneId.of(values.getAsString("zone"))
        val database = db.writableDatabase
        database.beginTransaction()
        try {
            if (recipe.isNotEmpty()) {
                val args = arrayOf(recipe, values.getAsString("startMs"), id)
                database.rawQuery("SELECT 1 FROM meals WHERE recipeId=? AND startMs=? AND id<>?", args).use {
                    require(!it.moveToFirst()) { "Recipe already scheduled at this time" }
                }
            }
            val where = if (local) "id=?" else "id=? AND recipeId <> ''"
            if (database.update("meals", values, where, arrayOf(id)) == 0)
                database.insertOrThrow("meals", null, values)
            database.setTransactionSuccessful()
        } finally {
            database.endTransaction()
        }
        context!!.contentResolver.notifyChange(mealsUri, null, 0)
        return Uri.withAppendedPath(mealsUri, id)
    }

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int {
        val local = internalCaller()
        val id = requireNotNull(uri.lastPathSegment)
        require(uri == Uri.withAppendedPath(mealsUri, id) && selection == null)
        val count = db.writableDatabase.delete("meals", if (local) "id=?" else "id=? AND recipeId <> ''", arrayOf(id))
        if (count > 0) context!!.contentResolver.notifyChange(mealsUri, null, 0)
        return count
    }

    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int =
        throw UnsupportedOperationException()
    override fun getType(uri: Uri): String? = null
}
