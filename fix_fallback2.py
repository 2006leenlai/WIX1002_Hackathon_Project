p = r"C:\Users\2006l\.ilmucode\workspace\default\fop-project\web\app.js"
src = open(p, encoding="utf-8").read()

def replace_once(old, new):
    global src
    assert src.count(old) == 1, "expected 1, got " + str(src.count(old)) + ": " + old[:60]
    src = src.replace(old, new)

old = '''  let reply = null;
  try {
    // recent turns as "user\u001Fbot\u001F..." (unit separator char never appears in normal text)
    const history = [...box.querySelectorAll(".chatbot-bubble:not(:last-child)")]
      .slice(-6).map(d => d.textContent).join("\u001F");
    const r = await api("/api/chatbot", { question: text, history, email: session.email });
    if (r.source === "gemini" && r.answer) reply = r.answer;
  } catch (e) { /* backend unreachable or not a student \u2014 fall through */ }

  // 2) fallback: built-in rule-based assistant (no API key / no internet)
  if (!reply) {
    await new Promise(r => setTimeout(r, 350));
    reply = chatbotReply(text);
  }
  typing.remove();
  chatbotAddSplit("bot", reply);
}'''
new = '''  let reply = null;
  let replySource = null;
  try {
    // recent turns as "user\u001Fbot\u001F..." (unit separator char never appears in normal text)
    const history = [...box.querySelectorAll(".chatbot-bubble:not(:last-child)")]
      .slice(-6).map(d => d.textContent).join("\u001F");
    const r = await api("/api/chatbot", { question: text, history, email: session.email });
    // the Java backend decides: Gemini reply OR its own Java rule-based fallback.
    // Both come from the backend \u2014 business logic stays in Java (per requirements).
    if (r.answer) { reply = r.answer; replySource = r.source; }
  } catch (e) { /* backend unreachable or not a student \u2014 fall through */ }

  // 2) fallback: backend unreachable entirely \u2014 show a clear offline message
  if (!reply) {
    await new Promise(r => setTimeout(r, 350));
    reply = "Cannot reach the CampusEvent server. Please make sure the Java backend is running, then try again.";
    replySource = "offline";
  }
  typing.remove();
  chatbotAddSplit("bot", reply, true, replySource);
}'''
replace_once(old, new)

old2 = '''function chatbotAddSplit(who, text, save = true){'''
new2 = '''function chatbotAddSplit(who, text, save = true, source = null){'''
replace_once(old2, new2)

old3 = '''  if (clean.length <= 1) { chatbotAddMsg(who, text, save); return; }
  clean.forEach(part => chatbotAddMsg(who, part, save));
}'''
new3 = '''  if (clean.length <= 1) { chatbotAddMsg(who, text, save, source); return; }
  clean.forEach(part => chatbotAddMsg(who, part, save, source));
}'''
replace_once(old3, new3)

old4 = '''function chatbotAddMsg(who, text, save = true){
  const box = $("chatbotMessages");
  const div = document.createElement("div");
  div.className = "chatbot-bubble " + who;
  div.textContent = text;'''
new4 = '''function chatbotAddMsg(who, text, save = true, source = null){
  const box = $("chatbotMessages");
  const div = document.createElement("div");
  div.className = "chatbot-bubble " + who + (source === "fallback" ? " src-fallback" : "");
  if (source === "gemini") div.classList.add("src-gemini");
  div.textContent = text;'''
replace_once(old4, new4)

open(p, "w", encoding="utf-8", newline="\n").write(src)
print("fallback fix applied")
