package dz.archive.inventory

import android.content.Context
import fi.iki.elonen.NanoHTTPD
import org.json.JSONObject

class ArchiveHttpServer(private val context: Context, private val store: ArchiveStore) : NanoHTTPD("0.0.0.0", 8080) {
    override fun serve(session: IHTTPSession): Response {
        val path = session.uri ?: "/"
        if (session.method == Method.OPTIONS) {
            return newFixedLengthResponse(Response.Status.OK, "text/plain", "").apply { addCorsHeaders(this) }
        }
        if (path == "/api/storage" && session.method == Method.GET) {
            return json(store.snapshot())
        }
        if (path == "/api/storage" && session.method == Method.POST) {
            return try {
                val files = HashMap<String, String>()
                session.parseBody(files)
                val body = files["postData"] ?: "{}"
                val obj = JSONObject(body)
                val key = obj.optString("key")
                if (key.isBlank()) return json(JSONObject().put("error", "missing key"), Response.Status.BAD_REQUEST)
                val result = store.update(key, if (obj.isNull("value")) "" else obj.optString("value"), obj.optBoolean("removed", false))
                json(result)
            } catch (e: Exception) {
                json(JSONObject().put("error", e.message ?: "bad request"), Response.Status.BAD_REQUEST)
            }
        }
        if (path == "/api/status") return json(JSONObject().put("ok", true).put("revision", store.snapshot().optLong("revision")))
        if (path == "/" || path == "/index.html") {
            return try {
                val html = context.assets.open("index.html").bufferedReader(Charsets.UTF_8).use { it.readText() }
                val seed = store.snapshot().toString().replace("<", "\\u003c").replace(">", "\\u003e").replace("&", "\\u0026")
                val bridge = """
<script>
(()=>{
 const seed=$seed, nativeSet=Storage.prototype.setItem, nativeRemove=Storage.prototype.removeItem, nativeClear=Storage.prototype.clear;
 let revision=Number(seed.revision||0), applying=false;
 const data=seed.data||{};
 Object.keys(data).forEach(k=>nativeSet.call(localStorage,k,String(data[k])));
 const send=(key,value,removed)=>{if(applying)return;fetch('/api/storage',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({key,value,removed})}).then(r=>r.json()).then(x=>{revision=Math.max(revision,Number(x.revision||0))}).catch(()=>{});};
 Storage.prototype.setItem=function(k,v){nativeSet.call(this,k,String(v));send(String(k),String(v),false)};
 Storage.prototype.removeItem=function(k){nativeRemove.call(this,k);send(String(k),null,true)};
 Storage.prototype.clear=function(){const keys=[];for(let i=0;i<this.length;i++)keys.push(this.key(i));nativeClear.call(this);keys.forEach(k=>send(k,null,true));};
 async function poll(){try{const r=await fetch('/api/storage',{cache:'no-store'});if(!r.ok)return;const x=await r.json();if(Number(x.revision||0)<=revision)return;const remote=x.data||{};let changed=false;applying=true;const current=[];for(let i=0;i<localStorage.length;i++)current.push(localStorage.key(i));current.forEach(k=>{if(!(k in remote)){nativeRemove.call(localStorage,k);changed=true}});Object.keys(remote).forEach(k=>{const v=String(remote[k]);if(localStorage.getItem(k)!==v){nativeSet.call(localStorage,k,v);changed=true}});revision=Number(x.revision||revision);applying=false;if(changed)location.reload();}catch(e){applying=false}}
 setInterval(poll,2500);window.addEventListener('online',poll);
})();
</script>
""".trimIndent()
                val output = html.replaceFirst(Regex("<head[^>]*>", RegexOption.IGNORE_CASE)) { it.value + bridge }
                newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8", output).apply {
                    addHeader("Cache-Control", "no-store")
                    addCorsHeaders(this)
                }
            } catch (e: Exception) { newFixedLengthResponse(Response.Status.INTERNAL_ERROR, "text/plain", e.message ?: "error") }
        }
        return newFixedLengthResponse(Response.Status.NOT_FOUND, "text/plain", "Not found")
    }

    private fun json(obj: JSONObject, status: Response.Status = Response.Status.OK): Response =
        newFixedLengthResponse(status, "application/json; charset=utf-8", obj.toString()).apply { addCorsHeaders(this) }

    private fun addCorsHeaders(response: Response) {
        response.addHeader("Access-Control-Allow-Origin", "*")
        response.addHeader("Access-Control-Allow-Methods", "GET, POST, OPTIONS")
        response.addHeader("Access-Control-Allow-Headers", "Content-Type")
        response.addHeader("Cache-Control", "no-store")
    }
}
