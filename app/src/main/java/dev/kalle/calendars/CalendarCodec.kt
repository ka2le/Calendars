package dev.kalle.calendars

import org.json.JSONArray
import org.json.JSONObject

object Codec{
 fun event(e:EventDraft)=JSONObject().put("id",e.id).put("source",e.source).put("provider",e.providerId).put("begin",e.instanceBegin).put("recurring",e.recurring).put("title",e.title).put("startDate",e.startDate).put("endDate",e.endDate).put("startTime",e.startTime).put("endTime",e.endTime).put("allDay",e.allDay).put("zone",e.zone).put("location",e.location).put("notes",e.notes).put("reviewRequired",e.reviewRequired).put("photo",e.photo).put("photoWarnings",e.photoWarnings)
 fun event(j:JSONObject)=EventDraft(j.getString("id"),j.getString("source"),if(j.has("provider"))j.getLong("provider")else null,if(j.has("begin"))j.getLong("begin")else null,j.optBoolean("recurring"),j.getString("title"),j.getString("startDate"),j.getString("endDate"),j.getString("startTime"),j.getString("endTime"),j.getBoolean("allDay"),j.getString("zone"),j.getString("location"),j.getString("notes"),j.optBoolean("reviewRequired"),j.optString("photo").takeUnless { it.isBlank() || it == "null" },j.optString("photoWarnings"))
 private fun list(a:JSONArray)=(0 until a.length()).map{event(a.getJSONObject(it))}
 fun encode(b:Book)=JSONObject().put("version",1).put("local",JSONArray(b.local.map(::event))).put("drafts",JSONArray(b.drafts.map(::event))).put("selected",JSONArray(b.selected.toList())).put("destination",b.destination).put("destinationExplicit",b.destinationExplicit).toString()
 fun decode(raw:String):Book{val j=JSONObject(raw);require(j.getInt("version")==1);return Book(list(j.getJSONArray("local")),list(j.getJSONArray("drafts")),j.getJSONArray("selected").let{a->(0 until a.length()).map{a.getString(it)}.toSet()},j.getString("destination"),j.optBoolean("destinationExplicit",j.getString("destination")!="local"))}
}
