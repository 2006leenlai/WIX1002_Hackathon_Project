const TIME_SLOTS = ["08:00-10:00","10:00-12:00","13:00-15:00","15:00-17:00","18:00-21:00"];

const ACTIVITY_TYPES = ["Lecture / Seminar","Workshop","Club Meeting","Sports","Concert / Performance","Ceremony","Study Group"];

let venues = [];
let bookings = []; // {id, venueId, date:'YYYY-MM-DD', slot, eventName, organizer, headcount, paxLimit, activity, status, requesterEmail, reason, chat, createdAt}
let leaveRequests = []; // {id, bookingId, email, name, reason, status:'pending'|'approved'|'rejected', createdAt}
let notifications = [];  // admin/organizer feed
let broadcasts = [];     // event announcements visible to every student

let user = "Student"; // organizer identity fallback
let session = null;   // { name, email } of logged-in student
let participations = []; // { email, bookingId, joinedAt, reminded }
let userNotifs = [];  // per-user notifications: { email, text, at }

let calYear, calMonth; // 1-12

/* ---------- persistence: ALL data lives in the Java backend ----------
 * The frontend is only a screen layer. Every read is a GET /api/state;
 * every write calls a Java API endpoint that enforces the business rules.
 * The backend saves everything to data/campusevent.txt (file I/O rule).
 */
async function api(path, params) {
  const body = new URLSearchParams(params || {}).toString();
  const res = await fetch(path, {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body
  });
  const data = await res.json();
  if (data.error) throw new Error(data.error);   // Java custom exceptions arrive here
  return data;
}
async function refreshState() {
  // viewer identity: the Java backend only includes chats we are allowed to see
  const email = session ? encodeURIComponent(session.email) : "";
  const role = session ? encodeURIComponent(session.role || "") : "";
  const res = await fetch(`/api/state?email=${email}&role=${role}`);
  const s = await res.json();
  venues = s.venues;
  bookings = s.bookings;
  broadcasts = s.broadcasts || [];
}
function save() { /* writes go through the Java API; nothing stored in the browser */ }
/* ---------- helpers ---------- */
function $(id){ return document.getElementById(id); }
function venueById(id){ return venues.find(v => v.id === id); }
function fmtDate(d){ return `${d.getFullYear()}-${String(d.getMonth()+1).padStart(2,'0')}-${String(d.getDate()).padStart(2,'0')}`; }
function todayStr(){ return fmtDate(new Date()); }
function prettyDate(s){
  const [y,m,d] = s.split('-').map(Number);
  return new Date(y, m-1, d).toLocaleDateString(undefined, { weekday:'short', year:'numeric', month:'short', day:'numeric' });
}
function toast(msg){
  const t = $("toast");
  t.textContent = msg; t.classList.add("show");
  setTimeout(() => t.classList.remove("show"), 2600);
}
function notify(text) {
  notifications.unshift({ text, at: Date.now() });
  notifications = notifications.slice(0, 30);
  renderBell();
}
function nextId(arr){ return arr.length ? Math.max(...arr.map(x=>x.id)) + 1 : 1; }

/* ---------- poster preview in booking form ---------- */
document.addEventListener("change", e => {
  if (e.target && e.target.id === "bfPoster" && e.target.files && e.target.files[0]) {
    const preview = $("bfPosterPreview");
    preview.src = URL.createObjectURL(e.target.files[0]);
    preview.style.display = "block";
  }
});

/* ---------- navigation ---------- */
document.querySelectorAll("nav button").forEach(btn => {
  btn.addEventListener("click", () => {
    document.querySelectorAll("nav button").forEach(b => b.classList.remove("active"));
    btn.classList.add("active");
    document.querySelectorAll(".page").forEach(p => p.classList.remove("active"));
    $("page-" + btn.dataset.page).classList.add("active");
    if (btn.dataset.page === "calendar") renderCalendar();
    if (btn.dataset.page === "discover") renderDiscover();
    if (btn.dataset.page === "mybookings") renderMyBookings();
    if (btn.dataset.page === "admin") renderAdmin();
    if (btn.dataset.page === "manage") renderManage();
    if (btn.dataset.page === "editvenue") renderEditVenue();
    if (btn.dataset.page === "venues") renderVenues();
  });
});

/* ---------- notifications (badge = unread only) ---------- */
// last time the user opened the notification panel; anything newer is "unread"
function lastReadKey(){ return "um_lastRead_" + (session ? session.email : "guest"); }
function getLastRead(){ return Number(localStorage.getItem(lastReadKey()) || 0); }
function setLastRead(t){ localStorage.setItem(lastReadKey(), String(t)); }

function toggleNotifPanel(e){
  if (e) e.stopPropagation();
  const panel = $("notifPanel");
  const opening = !panel.classList.contains("open");
  panel.classList.toggle("open");
  renderNotifs();
  // opening the panel marks everything as read -> badge disappears
  if (opening) setLastRead(Date.now());
  renderBell();
}
function countUnread(){
  let count = 0;
  const lr = getLastRead();
  // personal notifications (welcome, chat replies, reminders) - after login only
  if (session) {
    count += userNotifs.filter(n => n.email === session.email && n.at > lr).length;
  }
  // event broadcasts - visible to everyone, including guests
  count += broadcasts.filter(b => b.at > lr).length;
  // staff: pending booking requests they haven't decided yet
  if (session && session.role === "ADMIN") {
    count += bookings.filter(b => (b.status||"").toLowerCase() === "pending" && b.createdAt > lr).length;
  }
  return count;
}
function renderBell(){
  const count = countUnread();
  const badge = $("bellBadge");
  if (count > 0) { badge.style.display = "block"; badge.textContent = count; }
  else badge.style.display = "none";
}
function renderNotifs(){
  const panel = $("notifPanel");
  const lr = getLastRead();
  const items = [];
  // personal notifications only exist after login
  if (session) {
    userNotifs.filter(n => n.email === session.email && n.at > lr).forEach(n =>
      items.push(`<div class="notif-item">${n.text}<time>${new Date(n.at).toLocaleString()}</time></div>`));
  }
  // event broadcasts: everyone sees these, including before login
  broadcasts.filter(b => b.at > lr).forEach(b =>
    items.push(`<div class="notif-item">📢 ${b.text}<time>${new Date(b.at).toLocaleString()}</time></div>`));
  panel.innerHTML = items.length ? items.join("") : '<div class="notif-item">No unread notifications. 🎉</div>';
}
document.addEventListener("click", e => {
  if (!e.target.closest(".bell-wrap")) $("notifPanel").classList.remove("open");
});
document.addEventListener("click", e => {
  if (!e.target.closest(".notif-panel") && !e.target.closest(".notif-circle")) $("notifPanel").classList.remove("open");
});

/* ---------- venues page ---------- */
function renderVenues(){
  const typeSel = $("venueFilterType");
  if (typeSel.options.length <= 1) {
    ACTIVITY_TYPES.forEach(t => {
      const o = document.createElement("option"); o.value = t; o.textContent = t; typeSel.appendChild(o);
    });
  }
  const q = $("venueSearch").value.toLowerCase();
  const ft = typeSel.value;
  const list = venues.filter(v =>
    (!ft || v.activities.includes(ft)) &&
    (!q || v.name.toLowerCase().includes(q))
  );
  $("venueGrid").innerHTML = list.length ? list.map(v => `
    <div class="card venue-card" onclick="openVenueDay(${v.id}, '${todayStr()}')">
      <span class="type-chip">${(v.activities && v.activities.length) ? v.activities[0] : "-"}</span>
      <h3 style="margin-top:8px">${v.name}</h3>
      <div class="venue-meta">
        <span>👥 ${v.capacity} seats</span>
        <span>📅 ${bookingsFor(v.id).filter(b=>(b.status||"").toLowerCase()==="approved").length} upcoming bookings</span>
      </div>
      <div class="venue-facilities">🛠 ${v.facilities || "-"}</div>
      <div class="venue-facilities">⏰ Available: ${(v.availableSlots && v.availableSlots.length) ? (v.availableSlots.length === TIME_SLOTS.length ? "All slots" : v.availableSlots.join(", ")) : "All slots"}</div>
      <div class="hint">Tap to view schedule &amp; book a time</div>
    </div>
  `).join("") : '<div class="empty">No venues match your filter.</div>';
}
function bookingsFor(venueId){ return bookings.filter(b => b.venueId === venueId && b.date >= todayStr()); }

/* ---------- venue day modal (click a venue -> pick a time slot) ---------- */
function openModal(html){ $("modalContent").innerHTML = html; $("modalBackdrop").classList.add("open"); }
function closeModal(){ $("modalBackdrop").classList.remove("open"); }

function openVenueDay(venueId, date){
  const v = venueById(venueId);
  if (!v) return;
  renderVenueDayModal(venueId, date);
}
function renderVenueDayModal(venueId, date){
  const v = venueById(venueId);
  const venueSlots = (v.availableSlots && v.availableSlots.length) ? v.availableSlots : null; // null = all slots
  const dayBookings = bookings.filter(b => b.venueId === venueId && b.date === date && (b.status||"").toLowerCase() !== "rejected");
  const slotHtml = TIME_SLOTS.map(s => {
    const b = dayBookings.find(x => x.slot === s);
    if (b) {
      return `<div class="slot booked">${s}<small>${b.eventName} (${b.status})</small></div>`;
    }
    if (venueSlots && !venueSlots.includes(s)) {
      return `<div class="slot" style="opacity:0.55; cursor:not-allowed">${s}<small>Not available for this venue</small></div>`;
    }
    return `<div class="slot free" onclick="openBookForm(${venueId},'${date}','${s}')">${s}<small>Available</small></div>`;
  }).join("");
  openModal(`
    <h2>${v.name}</h2>
    <p class="hint">👥 ${v.capacity} seats · 🛠 ${v.facilities || "-"} · Suitable: ${(v.activities && v.activities.length) ? v.activities.join(", ") : "-"}</p>
    <label style="margin-top:16px">Date</label>
    <input type="date" value="${date}" onchange="renderVenueDayModal(${venueId}, this.value)">
    <h3 style="margin-top:16px">Time slots — click an available slot to book</h3>
    <div class="slot-grid">${slotHtml}</div>
  `);
}

/* ---------- booking form ---------- */
function openBookForm(venueId, date, slot){
  const v = venueById(venueId);
  const opts = ACTIVITY_TYPES.map(t => `<option value="${t}" ${v.activities.includes(t) ? "" : ""}>${t}</option>`).join("");
  const rentBlock = v.rentRequired ? `
    <div class="reason-block" style="background:var(--warning-light); color:#92400e; margin-top:12px">
      <b>This venue charges a rental fee of RM ${(v.rentFee || 0).toFixed(2)} per booking.</b>
      ${v.rentInfo ? `<div style="margin-top:4px">💵 ${v.rentInfo}</div>` : ""}
      <div class="hint" style="color:#92400e; margin-top:4px">After submitting your request, pay and upload your receipt in My Bookings (Venue fee column). The admin confirms it.</div>
    </div>` : "";
  openModal(`
    <h2>Book ${v.name}</h2>
    <p class="hint">${prettyDate(date)} · ${slot}</p>
    ${rentBlock}
    <label>Event name</label>
    <input id="bfName" placeholder="e.g. Coding Club Workshop">
    <label>Activity type</label>
    <select id="bfActivity">${opts}</select>
    <label>Booked by (who is booking this place)</label>
    <input id="bfOrganizer" placeholder="Full name of the person booking">
    <label>Contact number</label>
    <input id="bfContact" type="tel" placeholder="e.g. 012-345 6789">
    <label>Participant limit (how many students can join)</label>
    <input id="bfPaxLimit" type="number" min="1" placeholder="e.g. 150">
    <label>Why do you need this venue?</label>
    <textarea id="bfReason" rows="3" placeholder="Describe your event and why this venue is suitable — helps the admin approve faster."></textarea>
    <label style="margin-top:14px; font-weight:600">💰 Payment for participants (optional)</label>
    <label style="font-weight:400; margin-top:4px"><input type="checkbox" id="bfPaymentRequired" onchange="togglePaymentFields()" style="width:auto; margin-right:6px"> This event requires a participation fee</label>
    <div id="bfPaymentFields" style="display:none; margin-top:8px">
      <label>Fee amount (RM, per participant)</label>
      <input id="bfFee" type="number" min="1" step="0.50" placeholder="e.g. 10">
      <label>Payment instructions for participants</label>
      <textarea id="bfPaymentInfo" rows="2" placeholder="e.g. Pay to DuitNow 012-3456789 (Ali Zakaria) and reply in the chat with your receipt number."></textarea>
    </div>
    <label style="margin-top:14px; font-weight:600">👥 Team registration (optional)</label>
    <label style="font-weight:400; margin-top:4px"><input type="checkbox" id="bfTeamEvent" onchange="$('bfTeamFields').style.display=this.checked?'block':'none'" style="width:auto; margin-right:6px"> This is a team event (participants join in teams)</label>
    <div id="bfTeamFields" style="display:none; margin-top:8px">
      <label>Team size (students per team)</label>
      <input id="bfTeamSize" type="number" min="2" max="20" placeholder="e.g. 4">
      <p class="hint">Participants create a team (getting a short code like TEAM-7F3K) or join a friend's team with the code. The participant limit still counts people, not teams.</p>
    </div>
    <label>Event picture (poster/flyer) — participants will see it</label>
    <input id="bfPoster" type="file" accept="image/png,image/jpeg,image/gif">
    <img id="bfPosterPreview" style="display:none; max-width:100%; max-height:180px; border-radius:8px; margin-top:8px" alt="preview">
    <p class="hint">Your request will be sent to the admin. The admin can reply to you in the chat.</p>
    <button class="btn" onclick="submitBooking(${venueId},'${date}','${slot}')">📨 Submit Request</button>
    <button class="btn secondary" onclick="renderVenueDayModal(${venueId},'${date}')">← Back</button>
  `);
}
function togglePaymentFields(){
  const required = $("bfPaymentRequired").checked;
  $("bfPaymentFields").style.display = required ? "block" : "none";
}
async function submitBooking(venueId, date, slot){
  const name = $("bfName").value.trim();
  const activity = $("bfActivity").value;
  const paxLimit = parseInt($("bfPaxLimit").value, 10);
  const org = $("bfOrganizer").value.trim();
  const contact = $("bfContact").value.trim();
  const reason = $("bfReason").value.trim();
  if (!name) { toast("Please enter an event name."); return; }
  if (!org) { toast("Please write who is booking this place."); return; }
  if (!contact) { toast("Please enter a contact number."); return; }
  if (!/^[0-9+()\-.\s]{7,}$/.test(contact)) { toast("Contact number looks invalid (e.g. 012-345 6789)."); return; }
  if (!paxLimit || paxLimit < 1) { toast("Please set a participant limit for joining students."); return; }
  const paymentRequired = $("bfPaymentRequired").checked;
  const fee = paymentRequired ? parseFloat($("bfFee").value) : 0;
  const paymentInfo = paymentRequired ? $("bfPaymentInfo").value.trim() : "";
  if (paymentRequired && (!fee || fee < 0.5)) { toast("Please enter a valid fee (at least RM 0.50)."); return; }
  const teamEvent = $("bfTeamEvent").checked;
  const teamSize = teamEvent ? parseInt($("bfTeamSize").value, 10) : 0;
  if (teamEvent && (!teamSize || teamSize < 2)) { toast("Please set a team size (at least 2 per team)."); return; }
  try {
    const created = await api("/api/bookings/create", {
      venueId, date, slot, eventName: name, activity,
      headcount: paxLimit, paxLimit, organizer: org, contact,
      requesterEmail: session ? session.email : "", reason,
      paymentRequired: paymentRequired ? "true" : "false",
      fee: paymentRequired ? fee : "",
      paymentInfo,
      teamEvent: teamEvent ? "true" : "false",
      teamSize: teamEvent ? teamSize : ""
    });
    // upload the event picture if one was chosen
    const fileInput = $("bfPoster");
    if (fileInput.files && fileInput.files[0]) {
      const dataUrl = await new Promise((resolve, reject) => {
        const r = new FileReader();
        r.onload = () => resolve(r.result);
        r.onerror = reject;
        r.readAsDataURL(fileInput.files[0]);
      });
      try {
        await api("/api/upload-poster", { bookingId: created.id, data: dataUrl });
      } catch (upErr) { toast("Picture too big or failed: " + upErr.message); }
    }
    await refreshState();
    notify(`📨 Request submitted: "${name}" on ${prettyDate(date)} ${slot}.`);
    toast("Booking request submitted! Waiting for admin approval.");
    renderBell(); renderVenues();
    closeModal();
  } catch (e) {
    toast(e.message);   // e.g. SlotTakenException message from Java
  }
}

/* ---------- login (email only) vs signup (full profile) ---------- */
let loginMode = "student";
function setLoginMode(mode){
  loginMode = mode;
  $("tabStudent").className = mode === "student" ? "btn sm" : "btn sm secondary";
  $("tabStaff").className = mode === "staff" ? "btn sm" : "btn sm secondary";
  renderAuthUI();
}
function renderAuthUI(){
  const staff = loginMode === "staff";
  $("loginEmail").placeholder = staff ? "yourname@um.edu.my" : "yourname@siswa.um.edu.my";
  $("loginEmailLabel").textContent = staff ? "Staff email" : "Student email";
  $("signupMatricLabel").textContent = staff ? "Staff number" : "Matric number";
  const matricInput = document.querySelector("#signupMatric");
  if (matricInput) matricInput.placeholder = staff ? "e.g. STA001" : "e.g. 26004530";
  const contactInput = document.querySelector("#signupContact");
  if (contactInput) contactInput.placeholder = staff ? "e.g. 03-7967 5000" : "e.g. 012-345 6789";
  $("authHint").textContent = $("authBtn").dataset.mode === "signup"
    ? (staff ? "Create a staff account with your @um.edu.my email and profile details."
             : "Create your student account with your @siswa.um.edu.my email and profile details.")
    : (staff ? "Staff review and approve booking requests. Use your @um.edu.my staff email."
             : "Login with the @siswa.um.edu.my email you signed up with.");
}
function toggleSignupMode(){
  const btn = $("authBtn");
  const toSignup = btn.dataset.mode !== "signup";
  btn.dataset.mode = toSignup ? "signup" : "login";
  btn.textContent = toSignup ? "✅ Create Account" : "🔐 Login";
  $("authTitle").textContent = toSignup ? "Sign Up" : "Login to CampusEvent";
  $("signupFields").style.display = toSignup ? "block" : "none";
  $("signupCourseLabel").style.display = (toSignup && loginMode === "student") ? "block" : "none";
  $("signupCourse").style.display = (toSignup && loginMode === "student") ? "block" : "none";
  $("switchModeHint").innerHTML = toSignup
    ? 'Already have an account? <a href="#" onclick="toggleSignupMode(); return false;" style="color:var(--primary)">Log in</a>'
    : 'New here? <a href="#" onclick="toggleSignupMode(); return false;" style="color:var(--primary)">Sign up</a> to create your profile.';
  renderAuthUI();
}
async function login(){
  const btn = $("authBtn");
  const isSignup = btn.dataset.mode === "signup";
  const email = $("loginEmail").value.trim().toLowerCase();
  if (isSignup) {
    const name = $("signupName").value.trim();
    const matricNo = $("signupMatric").value.trim();
    const contact = $("signupContact").value.trim();
    const course = $("signupCourse") ? $("signupCourse").value.trim() : "";
    if (!name) { toast("Please enter your full name."); return; }
    if (!matricNo) { toast(loginMode === "staff" ? "Please enter your staff number." : "Please enter your matric number."); return; }
    if (!contact) { toast("Please enter your contact number."); return; }
    try {
      const u = await api("/api/signup", { email, name, course, matricNo, contact });
      session = { email: u.email, name: u.name, role: u.role, course: u.course };
      localStorage.setItem("um_session", JSON.stringify(session));
      notifyUser("👋 Welcome, " + u.name + "! Your account is created.");
      renderSession(); renderProfileChip(); renderDiscover();
      toast("Account created for " + u.email);
    } catch (e) { toast(e.message); }
  } else {
    try {
      const u = await api("/api/login", { email });
      session = { email: u.email, name: u.name, role: u.role, course: u.course };
      localStorage.setItem("um_session", JSON.stringify(session));
      // no notification on login — the greeting lives on the Discover page card
      renderSession(); renderProfileChip(); renderDiscover();
      toast("Logged in as " + u.email);
    } catch (e) { toast(e.message); }
  }
}
function logout(){
  session = null;
  localStorage.removeItem("um_session");
  renderSession(); renderProfileChip(); renderDiscover();
  // also drop any open chat panel state so the next visitor starts clean
  const panel = $("chatbotPanel");
  if (panel) panel.classList.remove("open");
}
function renderSession(){
  if (session) {
    $("loginCard").style.display = "none";
    $("userCard").style.display = "block";
    $("eventsCard").style.display = "block";
    document.querySelector("nav").style.display = "";
    $("userName").textContent = session.name;
    $("userEmail").textContent = session.email;
    // role-based tabs: staff only review bookings (Admin); students get venue/event tabs
    const isStaff = session.role === "ADMIN";
    document.querySelector('nav button[data-page="admin"]').style.display = isStaff ? "" : "none";
    document.querySelector('nav button[data-page="manage"]').style.display = "none";
    document.querySelector('nav button[data-page="editvenue"]').style.display = isStaff ? "" : "none";
    document.querySelector('nav button[data-page="venues"]').style.display = isStaff ? "none" : "";
    document.querySelector('nav button[data-page="calendar"]').style.display = isStaff ? "none" : "";
    document.querySelector('nav button[data-page="mybookings"]').style.display = isStaff ? "none" : "";
    document.querySelector('nav button[data-page="discover"]').style.display = "";
    // if staff are sitting on a page they can no longer see, move them to Admin
    if (isStaff) {
      const staffPages = ["venues", "calendar", "mybookings"];
      const onHiddenPage = staffPages.some(pg =>
        document.querySelector('nav button[data-page="' + pg + '"]').classList.contains("active"));
      if (onHiddenPage) document.querySelector('nav button[data-page="admin"]').click();
    } else {
      // students sitting on admin-only pages (e.g. after role switch) go to Discover
      const studentHidden = ["admin", "editvenue"];
      const onHiddenPage = studentHidden.some(pg =>
        document.querySelector('nav button[data-page="' + pg + '"]').classList.contains("active"));
      if (onHiddenPage) document.querySelector('nav button[data-page="discover"]').click();
    }
    if (isStaff) {
      $("reminderInfo").textContent = "Staff account: review and approve booking requests in the Admin tab.";
    } else {
      const mine = bookings.filter(b => isJoined(b.id)).length;
      $("reminderInfo").textContent = mine
        ? `You're attending ${mine} event${mine>1?"s":""}. A reminder is sent the day before each one.`
        : "Join any event below and it will be stored in your calendar with a day-before reminder.";
    }
    // the AI chatbot is a student-only helper: visible ONLY while a student
    // is logged in; staff and logged-out visitors never see it
    updateChatbotVisibility();
    // load this account's own private chat history on login
    chatbotLoadHistory();
    chatbotGreet();
  } else {
    // logged out: ONLY the login card is visible — no tabs, no events, nothing else
    $("loginCard").style.display = "block";
    $("userCard").style.display = "none";
    $("eventsCard").style.display = "none";
    document.querySelector("nav").style.display = "none";
    // make sure no page content shows behind the login card
    document.querySelectorAll(".page").forEach(p => p.classList.remove("active"));
    $("page-discover").classList.add("active");
    // initialize the Login / Sign up toggle hint on the login card
    toggleSignupMode(); toggleSignupMode();
    // logged out: NO chatbot at all (and wipe the panel so nothing lingers
    // on screen for the next person at a shared computer)
    updateChatbotVisibility();
    $("chatbotMessages").innerHTML = "";
  }
}
function updateChatbotVisibility(){
  const fab = $("chatbotFab");
  const panel = $("chatbotPanel");
  if (!fab || !panel) return;
  const allowed = !!(session && session.role !== "ADMIN");
  fab.style.display = allowed ? "" : "none";
  if (!allowed) panel.classList.remove("open");
}
function notifyUser(text){
  if (!session) return;
  userNotifs.unshift({ email: session.email, text, at: Date.now() });
  userNotifs = userNotifs.slice(0, 100);
  renderBell();
}

/* ---------- profile chip & modal ---------- */
function initialsOf(name){
  return name.split(/\s+/).filter(Boolean).slice(0, 2).map(w => w[0].toUpperCase()).join("") || "?";
}
function renderProfileChip(){
  if (session) {
    $("profileChip").style.display = "flex";
    $("chipName").textContent = session.name;
    $("chipEmail").textContent = session.email;
    $("avatarInitials").textContent = initialsOf(session.name);
  } else {
    $("profileChip").style.display = "none";
  }
}
async function openProfileModal(){
  if (!session) return;
  openModal(`
    <h2>My Profile</h2>
    <div class="profile-chip" style="background:var(--primary-light); border-color:var(--primary)">
      <div class="avatar">${initialsOf(session.name)}</div>
      <div class="profile-info">
        <span class="profile-name" style="color:var(--primary-dark)">${session.name}</span>
        <span class="profile-email" style="color:var(--gray-700)">${session.email}</span>
      </div>
    </div>
    <p class="hint" style="margin-top:12px">Update your profile — it stays saved in your account and loads automatically every time you log in.</p>
    <label>Full name</label>
    <input id="pfName" value="${session.name}">
    <label>Matric / staff number</label>
    <input id="pfMatric" value="">
    <label>Contact number</label>
    <input id="pfContact" type="tel" value="">
    ${session.role === "STUDENT" ? `<label>Course / Faculty</label>
    <input id="pfCourse" value="${session.course || ""}">` : ""}
    <div id="pfMsg" class="hint" style="margin-top:6px"></div>
    <button class="btn" onclick="saveProfile()">💾 Save Profile</button>
    <button class="btn secondary" onclick="logout(); closeModal()">Logout</button>
    <button class="btn secondary" onclick="closeModal()">Close</button>
  `);
  // load the saved private fields from the Java backend
  try {
    const me = await api("/api/profile/me", { email: session.email });
    $("pfMatric").value = me.matricNo || "";
    $("pfContact").value = me.contact || "";
    if ($("pfCourse")) $("pfCourse").value = me.course || "";
  } catch (e) { $("pfMsg").textContent = "Could not load saved profile: " + e.message; }
}
async function saveProfile(){
  const name = $("pfName").value.trim();
  const matricNo = $("pfMatric").value.trim();
  const contact = $("pfContact").value.trim();
  const course = $("pfCourse") ? $("pfCourse").value.trim() : "";
  if (!name) { toast("Please enter your full name."); return; }
  if (!matricNo) { toast("Please enter your matric/staff number."); return; }
  if (!contact) { toast("Please enter your contact number."); return; }
  try {
    const me = await api("/api/profile/update", {
      email: session.email, name, matricNo, contact, course
    });
    session.name = me.name;
    if (me.course) session.course = me.course;
    localStorage.setItem("um_session", JSON.stringify(session));
    renderProfileChip();
    $("pfMsg").textContent = "✅ Profile saved — it will load automatically next time you log in.";
    toast("Profile updated and saved.");
  } catch (e) { $("pfMsg").textContent = "⚠️ " + e.message; }
}

/* ---------- discover events / participate ---------- */
function confirmedEvents(){
  return bookings.filter(b => (b.status||"").toLowerCase() === "approved" && b.date >= todayStr())
                 .sort((a,b) => (a.date + a.slot).localeCompare(b.date + b.slot));
}
function joinedCount(id){
  const b = bookings.find(x => x.id === id);
  return b ? (b.going || 0) : 0;
}
function pendingLeaveFor(id){
  // leave requests for MY events are returned by the Java backend inside each booking
  return false; // frontend cannot see others' pending state; organizer view uses booking.leaveRequests
}
function isJoined(id){
  const b = bookings.find(x => x.id === id);
  return !!(session && b && (b.participants || []).some(p => p.email === session.email));
}
/* team roster for team events: "Team A (4/4): Ali, Siti, Mei, Raj — FULL" */
function renderTeamRoster(b){
  const teams = b.teams || [];
  if (!teams.length) return "";
  const myCode = session ? ((b.participants || []).find(p => p.email === session.email) || {}).teamCode : "";
  const rows = teams.map((t, i) => {
    const members = t.members || [];
    const size = b.teamSize || 0;
    const isFull = members.length >= size;
    const mine = myCode && myCode === t.code;
    const names = members.map(m => m.name).join(", ");
    return `<div class="reason-block" style="background:${mine ? "var(--primary-light)" : "var(--gray-50)"}; color:${mine ? "var(--primary-dark)" : "var(--gray-700)"}; margin-top:6px">
      <b>Team ${String.fromCharCode(65 + (i % 26))} (${members.length}/${size})${mine ? " — your team" : ""}</b>
      <span class="badge" style="text-transform:none; margin-left:6px; background:${isFull ? "var(--danger-light); color:var(--danger)" : "var(--success-light); color:var(--success)"}">${isFull ? "FULL" : `${size - members.length} slot${size - members.length > 1 ? "s" : ""} left`}</span>
      <div style="margin-top:4px; font-size:0.85rem">${names || "No members yet"}</div>
    </div>`;
  }).join("");
  return `<div style="margin-top:8px">${rows}</div>`;
}
function renderDiscover(){
  const evs = confirmedEvents();
  $("eventList").innerHTML = evs.length ? evs.map(b => {
    const v = venueById(b.venueId);
    const going = joinedCount(b.id);
    const limit = b.paxLimit || b.headcount;
    const full = going >= limit;
    const joined = isJoined(b.id);
    const pct = Math.min(100, Math.round(going / limit * 100));
    const posterImg = b.poster ? `<img src="/${b.poster}" alt="${b.eventName} poster" style="width:100%; max-height:200px; object-fit:cover; border-radius:8px; margin-top:8px">` : "";
    const teamBlock = b.teamEvent ? renderTeamRoster(b) : "";
    return `<div class="rec-card event-card">
      <span class="badge approved">${b.activity}</span>
      ${b.paymentRequired ? `<span class="badge" style="background:var(--warning-light); color:var(--warning)">💰 RM ${(b.fee || 0).toFixed(2)}</span>` : ""}
      ${b.teamEvent ? `<span class="badge" style="background:var(--primary-light); color:var(--primary-dark)">👥 Teams of ${b.teamSize}</span>` : ""}
      ${posterImg}
      <h3 style="margin-top:6px">${b.eventName}</h3>
      <p class="hint" style="margin-top:0">📅 ${prettyDate(b.date)} · ⏰ ${b.slot} · 📍 ${v ? v.name : "?"} · by ${b.organizer}</p>
      ${b.contact ? `<p class="hint" style="margin-top:0">📞 Organizer contact: <b>${b.contact}</b></p>` : ""}
      ${teamBlock}
      <div class="pax-bar-wrap" title="${going} of ${limit} places taken">
        <div class="pax-bar" style="width:${pct}%"></div>
      </div>
      <p class="hint ${full ? 'full-text' : ''}">${full ? "😔 Sorry, we are full!" : `👥 ${going} / ${limit} places taken`}</p>
      ${session && session.role === "ADMIN" ? "" : `
      <div class="dual-btn-row">
        ${joined
          ? (pendingLeaveFor(b.id)
            ? `<button class="btn sm participate-btn" disabled style="opacity:0.55; cursor:not-allowed">⏳ Leave requested</button>`
            : `<button class="btn sm danger participate-btn" onclick="openLeaveModal(${b.id})">✓ Going — request to leave</button>`)
          : (full
            ? `<button class="btn sm participate-btn" disabled style="opacity:0.55; cursor:not-allowed">😔 Full</button>`
            : `<button class="btn sm success participate-btn" onclick="openJoinModal(${b.id})">🙌 Participate</button>`)}
      </div>`}
      ${session && b.requesterEmail === session.email ? renderOrganizerLeaveInbox(b.id) : ""}
    </div>`;
  }).join("") : '<div class="empty">No confirmed events yet. Check back soon!</div>';

  // "Events I'm Attending" is a student feature — admins can't attend events
  if (session && session.role !== "ADMIN") {
    $("myEventsCard").style.display = "block";
    const mine = confirmedEvents().filter(b => isJoined(b.id));
    $("myEventsList").innerHTML = mine.length ? mine.map(b => {
      const v = venueById(b.venueId);
      // payment status + submit button for paid events
      const me = (b.participants || []).find(p => p.email === session.email);
      let paymentLine = "";
      if (b.paymentRequired) {
        const st = (me && me.paymentStatus) || "pending";
        if (st === "paid") {
          paymentLine = `<p class="hint" style="color:var(--success); margin-top:6px">💰 RM ${(b.fee||0).toFixed(2)} · ✅ Paid</p>`;
        } else if (st === "submitted") {
          paymentLine = `<p class="hint" style="color:var(--warning); margin-top:6px">💰 RM ${(b.fee||0).toFixed(2)} · ⏳ Waiting for organizer to confirm</p>`;
        } else if (st === "rejected") {
          const deadlineLeft = paymentDeadlineText(me);
          paymentLine = `<p class="hint" style="color:var(--danger); margin-top:6px">💰 RM ${(b.fee||0).toFixed(2)} · ❌ Payment rejected</p>
            <p class="hint" style="color:var(--danger)">⏰ Re-upload your receipt within: ${deadlineLeft}</p>
            <p class="hint">After the deadline you'll be removed from the event so others can take the seat.</p>
            <button class="btn sm success" style="margin-top:6px" onclick="openPaymentSubmit(${b.id})">📨 Re-upload receipt</button>`;
        } else {
          paymentLine = `<p class="hint" style="color:var(--warning); margin-top:6px">💰 RM ${(b.fee||0).toFixed(2)} · Payment pending</p>
            <button class="btn sm success" style="margin-top:6px" onclick="openPaymentSubmit(${b.id})">📨 Upload receipt / submit payment</button>`;
        }
      }
      return `<div class="rec-card">
        <h3>${b.eventName}${b.paymentRequired ? ' <span class="badge" style="background:var(--warning-light); color:var(--warning)">💰 RM ' + (b.fee||0).toFixed(2) + '</span>' : ""}${b.teamEvent ? ' <span class="badge" style="background:var(--primary-light); color:var(--primary-dark)">👥 Teams of ' + b.teamSize + '</span>' : ""}</h3>
        <p class="hint" style="margin-top:0">📅 ${prettyDate(b.date)} · ⏰ ${b.slot} · 📍 ${v ? v.name : "?"} · by ${b.organizer}</p>
        ${b.contact ? `<p class="hint" style="margin-top:0">📞 Organizer contact: <b>${b.contact}</b></p>` : ""}
        <p class="hint">🔔 Reminder: day before (${prettyDate(dayBefore(b.date))})</p>
        ${b.teamEvent && me && me.teamCode ? `<div class="reason-block" style="background:var(--primary-light); color:var(--primary-dark)">
          👥 <b>Your team code: ${me.teamCode}</b> — share it with friends who haven't joined yet.
        </div>` : ""}
        ${b.teamEvent ? renderTeamRoster(b) : ""}
        ${paymentLine}
      </div>`;
    }).join("") : '<div class="empty">You haven\'t joined any events yet.</div>';
  } else {
    $("myEventsCard").style.display = "none";
  }

  // "Events I'm Organizing" — only events this student created (requesterEmail matches),
  // mirroring the attending card's detail but for organizing instead
  if (session && session.role !== "ADMIN") {
    $("myOrganizingCard").style.display = "block";
    const organized = bookings.filter(b =>
        session && b.requesterEmail === session.email &&
        (b.status||"").toLowerCase() !== "rejected"
      ).sort((a,b) => (a.date + a.slot).localeCompare(b.date + b.slot));
    $("myOrganizingList").innerHTML = organized.length ? organized.map(b => {
      const v = venueById(b.venueId);
      const going = joinedCount(b.id);
      const limit = b.paxLimit || b.headcount;
      let paymentLine = "";
      if (b.paymentRequired) {
        const parts = b.participants || [];
        const paidCount = parts.filter(p => (p.paymentStatus || "") === "paid").length;
        const submittedCount = parts.filter(p => (p.paymentStatus || "") === "submitted").length;
        paymentLine = `<p class="hint" style="color:var(--warning); margin-top:6px">💰 RM ${(b.fee||0).toFixed(2)} · ✅ ${paidCount} paid${submittedCount ? ` · ⏳ ${submittedCount} waiting` : ""}</p>
          <button class="btn sm secondary" style="margin-top:6px" onclick="openPaymentTracker(${b.id})">💰 Track payments</button>`;
      }
      return `<div class="rec-card">
        <h3>${b.eventName}${b.paymentRequired ? ' <span class="badge" style="background:var(--warning-light); color:var(--warning)">💰 RM ' + (b.fee||0).toFixed(2) + '</span>' : ""}</h3>
        <p class="hint" style="margin-top:0">📅 ${prettyDate(b.date)} · ⏰ ${b.slot} · 📍 ${v ? v.name : "?"}</p>
        <p class="hint">👥 ${going} of ${limit} places taken · <span class="badge ${(b.status||"").toLowerCase()}">${b.status}</span></p>
        ${paymentLine}
      </div>`;
    }).join("") : '<div class="empty">You haven\'t organized any events yet. Book a venue from the Venues tab to create one!</div>';
  } else {
    $("myOrganizingCard").style.display = "none";
  }
  renderMyOrganizing();
}
function openJoinModal(bookingId){
  if (!session) { toast("Login with your Siswa email first."); return; }
  const b = bookings.find(x => x.id === bookingId);
  if (!b) return;
  const v = venueById(b.venueId);
  const going = joinedCount(b.id);
  const limit = b.paxLimit || b.headcount;
  const paymentBlock = b.paymentRequired ? `
    <div class="reason-block" style="background:var(--warning-light); color:#92400e; margin-top:12px">
      💰 <b>This event requires a payment of RM ${(b.fee || 0).toFixed(2)}.</b>
      ${b.paymentInfo ? `<div style="margin-top:4px">💵 ${b.paymentInfo}</div>` : ""}
      <label style="margin-top:8px">Payment reference (receipt number) — required</label>
      <input id="joinPayNote" placeholder="e.g. DuitNow receipt 8837192">
      <label>Receipt image (screenshot of your payment) — required</label>
      <input id="joinPayReceipt" type="file" accept="image/png,image/jpeg,image/gif">
    </div>` : "";
  const teamBlock = b.teamEvent ? `
    <div class="reason-block" style="background:var(--primary-light); color:var(--primary-dark); margin-top:12px">
      👥 <b>This is a team event — teams of ${b.teamSize}.</b>
      <div style="margin-top:8px">
        <label style="font-weight:400"><input type="radio" name="teamAction" value="create" checked onchange="$('joinTeamCodeRow').style.display='none'" style="width:auto; margin-right:6px"> Create a new team (you'll get a code to share)</label><br>
        <label style="font-weight:400"><input type="radio" name="teamAction" value="join" onchange="$('joinTeamCodeRow').style.display='block'" style="width:auto; margin-right:6px"> Join a friend's team</label>
      </div>
      <div id="joinTeamCodeRow" style="display:none; margin-top:8px">
        <label>Team code</label>
        <input id="joinTeamCode" placeholder="e.g. TEAM-7F3K" style="text-transform:uppercase">
      </div>
    </div>` : "";
  openModal(`
    <h2>🙌 Join "${b.eventName}"</h2>
    <p class="hint" style="margin-top:0">${prettyDate(b.date)} · ${b.slot} · ${v ? v.name : "?"} · by ${b.organizer}</p>
    <p class="hint">👥 ${going} of ${limit} places taken</p>
    ${paymentBlock}
    ${teamBlock}
    <label>Your full name</label>
    <input id="joinName" value="${session.name}">
    <label>Course / Faculty</label>
    <input id="joinCourse" placeholder="e.g. Bachelor of Computer Science (FAKUM)">
    <label>Year of study</label>
    <input id="joinYear" placeholder="e.g. Year 1">
    <label>Contact number</label>
    <input id="joinContact" type="tel" placeholder="e.g. 012-345 6789">
    <button class="btn success" onclick="confirmJoin(${bookingId})">Confirm Participation</button>
    <button class="btn secondary" onclick="closeModal()">Cancel</button>
  `);
}
async function confirmJoin(bookingId){
  if (!session) return;
  const b = bookings.find(x => x.id === bookingId);
  if (!b) return;
  const name = $("joinName").value.trim();
  const course = $("joinCourse").value.trim();
  const year = $("joinYear") ? $("joinYear").value.trim() : "";
  const contact = $("joinContact") ? $("joinContact").value.trim() : "";
  if (!name) { toast("Please enter your name."); return; }
  if (!course) { toast("Please enter your course/faculty."); return; }
  if (!year) { toast("Please enter your year of study."); return; }
  if (!contact) { toast("Please enter your contact number."); return; }
  // team selection (only for team events)
  let teamAction = "", teamCode = "";
  if (b.teamEvent) {
    const sel = document.querySelector('input[name="teamAction"]:checked');
    teamAction = sel ? sel.value : "";
    if (teamAction === "join") {
      teamCode = $("joinTeamCode").value.trim();
      if (!teamCode) { toast("Please enter your friend's team code."); return; }
    }
  }
  try {
    // join FIRST (creates the participation), then submit the payment details
    const r = await api("/api/join", { bookingId, email: session.email, name, course, year, contact, teamAction, teamCode });
    if (b.paymentRequired) {
      const payNote = $("joinPayNote") ? $("joinPayNote").value.trim() : "";
      const payFile = $("joinPayReceipt") && $("joinPayReceipt").files && $("joinPayReceipt").files[0];
      if (!payNote) { toast("Please enter your payment reference (receipt number)."); return; }
      if (!payFile) { toast("Please upload your receipt image (screenshot of your payment)."); return; }
      const dataUrl = await new Promise((resolve, reject) => {
        const r2 = new FileReader();
        r2.onload = () => resolve(r2.result);
        r2.onerror = reject;
        r2.readAsDataURL(payFile);
      });
      await api("/api/payment/receipt", { bookingId, email: session.email, data: dataUrl });
      await api("/api/payment/mark", { bookingId, email: session.email, action: "submitted", note: payNote });
    }
    await refreshState();
    const v = venueById(b.venueId);
    notifyUser(`🎟️ You're going to "${b.eventName}" — ${prettyDate(b.date)}, ${b.slot} at ${v ? v.name : "?"}. Saved to your calendar. Reminder on ${prettyDate(dayBefore(b.date))}.`);
    // show the new team code so the creator can share it with friends
    if (r.teamCode && teamAction === "create") {
      openModal(`<h2>🎟️ You're in, ${name.split(" ")[0]}!</h2>
        <div class="reason-block" style="background:var(--primary-light); color:var(--primary-dark); text-align:center">
          <div class="hint" style="color:var(--primary-dark)">Your team code — share it with your friends:</div>
          <div style="font-size:1.6rem; font-weight:800; letter-spacing:2px; margin-top:6px">${r.teamCode}</div>
        </div>
        <p class="hint">Friends enter this code when joining "${b.eventName}" to land in your team (max ${b.teamSize} members). ${r.limit - r.going} places left in the event.</p>
        <button class="btn" onclick="closeModal()">Done</button>`);
    } else {
      toast(`You're in, ${name.split(" ")[0]}! ${r.limit - r.going} places left.`);
      closeModal();
    }
    renderDiscover(); renderBell();
  } catch (e) {
    // EventFull/TeamFull exceptions from Java arrive here — anything else (e.g. server
    // unreachable / "Failed to fetch") gets its own honest message
    if (String(e.message).includes("full") || String(e.message).includes("Full")) {
      openModal(`<h2>😔 Sorry, we are full!</h2><p class="hint">${e.message}</p>
        <button class="btn secondary" onclick="closeModal()">OK</button>`);
    } else if (String(e.message).includes("fetch") || String(e.message).includes("Network")) {
      openModal(`<h2>🔌 Cannot reach the server</h2><p class="hint">The backend is not responding. Please make sure the server is running (java -cp bin CampusEventServer) and try again.</p>
        <button class="btn secondary" onclick="closeModal()">OK</button>`);
    } else if (String(e.message).includes("Team code not found")) {
      toast(e.message);
    } else {
      toast(e.message);
    }
  }
}
function dayBefore(dateStr){
  const [y,m,d] = dateStr.split("-").map(Number);
  const dt = new Date(y, m-1, d); dt.setDate(dt.getDate()-1);
  return fmtDate(dt);
}
function openLeaveModal(bookingId){
  if (!session) return;
  const b = bookings.find(x => x.id === bookingId);
  if (!b) return;
  openModal(`
    <h2>Request to leave "${b.eventName}"</h2>
    <p class="hint" style="margin-top:0">Leaving needs the organizer's approval. Tell ${b.organizer} why you can't attend.</p>
    <label>Reason for leaving</label>
    <textarea id="leaveReason" rows="3" placeholder="e.g. I have an exam at the same time."></textarea>
    <button class="btn danger" onclick="submitLeaveRequest(${bookingId})">Send leave request</button>
    <button class="btn secondary" onclick="closeModal()">Cancel</button>
  `);
}
async function submitLeaveRequest(bookingId){
  if (!session) return;
  const b = bookings.find(x => x.id === bookingId);
  const reason = $("leaveReason").value.trim();
  if (!reason) { toast("Please give a reason so the organizer can decide."); return; }
  if (!b || !isJoined(bookingId)) return;
  try {
    await api("/api/leave/request", { bookingId, email: session.email, reason });
    await refreshState();
    notifyUser(`📨 Leave request sent to ${b.organizer} for "${b.eventName}". You're still attending until they approve.`);
    toast("Leave request sent — waiting for organizer approval.");
    closeModal(); renderDiscover(); renderBell();
  } catch (e) { toast(e.message); }
}
function renderOrganizerLeaveInbox(bookingId){
  const b = bookings.find(x => x.id === bookingId);
  const reqs = (b && b.leaveRequests) || [];
  if (!reqs.length) return "";
  return `<div class="reason-block" style="background:var(--danger-light); color:#991b1b">
    <b>⏳ ${reqs.length} leave request(s) waiting for your approval:</b>
    ${reqs.map(r => `<div style="margin-top:8px">👤 <b>${r.name}</b> — "${r.reason}"
      <button class="btn sm success" style="margin-left:6px" onclick="decideLeave(${r.id}, true)">Approve leave</button>
      <button class="btn sm danger" onclick="decideLeave(${r.id}, false)">Keep them</button></div>`).join("")}
  </div>`;
}
async function decideLeave(reqId, approve){
  try {
    await api("/api/leave/decide", { id: reqId, approve });
    await refreshState();
    toast(approve ? "Leave approved — place freed up." : "Leave declined — participant kept.");
    renderDiscover(); renderBell();
  } catch (e) { toast(e.message); }
}

/* ---------- day-before reminders ---------- */
function checkReminders(){
  if (!session) return;
  const tomorrow = fmtDate(new Date(Date.now() + 86400000));
  bookings.forEach(b => {
    if ((b.status||"").toLowerCase() === "approved" && b.date === tomorrow && isJoined(b.id)) {
      const v = venueById(b.venueId);
      const key = "um_reminded_" + session.email + "_" + b.id;
      if (!localStorage.getItem(key)) {
        notifyUser(`⏰ Reminder: "${b.eventName}" is TOMORROW — ${b.slot} at ${v ? v.name : "?"}. Don't forget!`);
        localStorage.setItem(key, "1");
      }
    }
  });
}
/* ================================================================
 * AI CHATBOT — detects what the student asks and answers from the
 * live venue data. Runs fully offline (rule-based NLU, no external
 * AI service). Replaces the old "Find a Venue" page.
 * ================================================================ */
function toggleChatbot(){
  const panel = $("chatbotPanel");
  const opening = !panel.classList.contains("open");
  panel.classList.toggle("open");
  if (opening) {
    const box = $("chatbotMessages");
    box.scrollTop = box.scrollHeight;
    $("chatbotInput").focus();
  }
}
/* chat history is private per account: stored under a key that includes
 * the logged-in email, so user A never sees user B's conversation */
function chatbotStorageKey(){
  // history exists ONLY for logged-in students — no guest/shared key at all
  return "um_chatbot_" + (session ? session.email : "");
}
function chatbotSaveHistory(){
  if (!session) return;  // never persist chats for logged-out visitors
  const msgs = [...$("chatbotMessages").children].map(d => ({ who: d.classList.contains("user") ? "user" : "bot", text: d.textContent }));
  localStorage.setItem(chatbotStorageKey(), JSON.stringify(msgs));
}
function chatbotLoadHistory(){
  $("chatbotMessages").innerHTML = "";
  if (!session) return;  // nothing to load when nobody is logged in
  // one-time cleanup: remove the old shared guest history from earlier versions
  if (localStorage.getItem("um_chatbot_guest")) localStorage.removeItem("um_chatbot_guest");
  try {
    const saved = JSON.parse(localStorage.getItem(chatbotStorageKey()) || "[]");
    saved.forEach(m => chatbotAddMsg(m.who, m.text, false));
  } catch (e) { /* corrupted history - start fresh */ }
}
function chatbotClearHistory(){
  // wipe the visible panel AND the stored history for the current account
  $("chatbotMessages").innerHTML = "";
  localStorage.removeItem(chatbotStorageKey());
  chatbotGreet();
}
function chatbotGreet(){
  if ($("chatbotMessages").children.length) return;
  chatbotAddMsg("bot", "Hi! 👋 I'm the CampusEvent assistant.", false);
  chatbotAddMsg("bot", "Tell me about your event — how many students and what activity — and I'll suggest venues. 🤖", false);
}
function chatbotAddMsg(who, text, save = true){
  const box = $("chatbotMessages");
  const div = document.createElement("div");
  div.className = "chatbot-bubble " + who;
  div.textContent = text;
  box.appendChild(div);
  box.scrollTop = box.scrollHeight;
  if (save) chatbotSaveHistory();
}
/* long AI answers are split into several short bubbles (like real chat):
 * each paragraph or bullet group becomes its own bubble */
function chatbotAddSplit(who, text, save = true){
  // split the reply into chat-sized bubbles: one per paragraph or bullet line
  const rawLines = String(text).split("\n");
  const parts = [];
  let current = [];
  rawLines.forEach(line => {
    const isBullet = /^\s*([*•-]|\d+\.)\s+/.test(line) || line.trim().startsWith("**");
    if (isBullet && current.length) {
      parts.push(current.join("\n"));
      current = [];
    }
    current.push(line);
    if (!isBullet && line.trim() === "") current = [];
  });
  if (current.length) parts.push(current.join("\n").trim());
  const clean = parts.map(s => s.trim()).filter(Boolean);
  if (clean.length <= 1) { chatbotAddMsg(who, text, save); return; }
  clean.forEach(part => chatbotAddMsg(who, part, save));
}
async function sendChatbotMsg(){
  const input = $("chatbotInput");
  const text = input.value.trim();
  if (!text) return;
  if (!session || session.role === "ADMIN") return;  // chatbot is for logged-in students only
  input.value = "";
  chatbotAddMsg("user", text);
  const box = $("chatbotMessages");
  const typing = document.createElement("div");
  typing.className = "chatbot-bubble bot";
  typing.textContent = "…";
  box.appendChild(typing);
  box.scrollTop = box.scrollHeight;

  // 1) try the real LLM (Gemini) via the Java backend — it does the calling,
  //    prompt engineering and venue-context feeding server-side
  let reply = null;
  try {
    // recent turns as "user\u001Fbot\u001F..." (unit separator char never appears in normal text)
    const history = [...box.querySelectorAll(".chatbot-bubble:not(:last-child)")]
      .slice(-6).map(d => d.textContent).join("\u001F");
    const r = await api("/api/chatbot", { question: text, history, email: session.email });
    if (r.source === "gemini" && r.answer) reply = r.answer;
  } catch (e) { /* backend unreachable or not a student — fall through */ }

  // 2) fallback: built-in rule-based assistant (no API key / no internet)
  if (!reply) {
    await new Promise(r => setTimeout(r, 350));
    reply = chatbotReply(text);
  }
  typing.remove();
  chatbotAddSplit("bot", reply);
}

/* ---------- intent detection ---------- */
function chatbotReply(raw){
  const msg = " " + raw.toLowerCase() + " ";
  const has = (...words) => words.some(w => msg.includes(w));

  // greetings
  if (has("hello", "hi ", " hey", "good morning", "good afternoon", "assalam")) {
    return "Hello! 😊 How can I help? Tell me about your event (how many students, what activity) and I'll suggest venues.";
  }
  if (has("thank", "tq", "terima kasih")) {
    return "You're welcome! 🤖 Good luck with your event. Ask me anytime.";
  }

  // "my bookings" intent
  if (has("my booking", "my request", "my event", "my status", "booked before", "my requests")) {
    if (!session) return "You're not logged in. Log in with your @siswa.um.edu.my email first, then ask me again and I can check your bookings. 🔐";
    const mine = bookings.filter(b => b.organizer === user || b.requesterEmail === session.email);
    if (!mine.length) return "You have no booking requests yet. 📋 Tell me about your event (e.g. \"venue for 50 students, club meeting\") and I'll suggest one you can book.";
    return "Your booking requests:\n" + mine.slice(0, 5).map(b => {
      const v = venueById(b.venueId);
      return `• "${b.eventName}" — ${v ? v.name : "?"}, ${b.date} ${b.slot} — ${b.status}`;
    }).join("\n") + "\n\nYou can edit or cancel them in the My Bookings tab. ✏️";
  }

  // events joining intent
  if (has("join", "participate", "attend", "going to")) {
    const evs = confirmedEvents().slice(0, 5);
    if (!evs.length) return "There are no confirmed upcoming events right now. Check back soon! 📅";
    return "Here are the upcoming confirmed events you can join:\n" + evs.map(b => {
      const v = venueById(b.venueId);
      return `• "${b.eventName}" — ${v ? v.name : "?"}, ${b.date} ${b.slot} (${b.going || 0}/${b.paxLimit || b.headcount} places taken)`;
    }).join("\n") + "\n\nUse the Participate button on the Discover page to join. 🙌";
  }

  // how to book / help
  if (has("how to book", "how do i book", "how can i book", "book a venue", "make a booking", "help")) {
    return "How to book a venue:\n1. Go to the Venues tab 🏛️\n2. Click a venue card\n3. Pick a date and click an available time slot\n4. Fill in the event details and submit\n\nThe admin will approve your request and you'll get a notification. 💬\n\nOr just tell me what you need — e.g. \"venue for 80 students, seminar\" — and I'll recommend options.";
  }

  // time-slot question about a specific venue
  if (has("slot", "time slot", "what time", "available time", "opening hour")) {
    const v = findVenueInText(raw);
    if (v) {
      const slots = (v.availableSlots && v.availableSlots.length) ? v.availableSlots : TIME_SLOTS;
      return `${v.name} is available for: ${slots.join(", ")}. ⏰\nOpen the Venues tab and click the venue to see which slots are still free on your date.`;
    }
    return "Time slots available across venues: " + TIME_SLOTS.join(", ") + ". ⏰\nTell me a venue name (e.g. \"DTC slots\") and I'll show that venue's times.";
  }

  // capacity question about a specific venue
  if (has("capacity", "how many people", "how many students", "seats", "fit") && findVenueInText(raw)) {
    const v = findVenueInText(raw);
    return `${v.name} has a capacity of ${v.capacity} students. 👥\nFacilities: ${v.facilities || "-"}\nSuitable for: ${(v.activities || []).join(", ") || "-"}`;
  }

  // facilities question (with or without venue)
  if (has("projector", "whiteboard", "sound system", "pa system", "stage", "pool", "court", "field", "3d print", "facilit")) {
    const kw = ["projector", "whiteboard", "sound system", "pa system", "stage", "pool", "court", "field", "3d print"].find(k => msg.includes(k));
    const matches = venues.filter(v => (v.facilities || "").toLowerCase().includes(kw));
    if (matches.length) {
      return `Venues with "${kw}":\n` + matches.slice(0, 5).map(v => `• ${v.name} — 👥 ${v.capacity} seats`).join("\n") + "\n\nWant details on any of these? 🤖";
    }
  }

  // activity-type venue search
  const activityHit = ACTIVITY_TYPES.find(t => t && t !== "" && msg.includes(t.toLowerCase().split(" / ")[0]));
  if (activityHit || has("lecture", "seminar", "workshop", "meeting", "sport", "concert", "performance", "exam", "ceremony", "study group", "swim", "football", "futsal", "basketball", "theatre", "drama")) {
    let activity = activityHit;
    if (!activity) {
      if (has("lecture", "seminar")) activity = "Lecture / Seminar";
      else if (has("workshop")) activity = "Workshop";
      else if (has("meeting")) activity = "Club Meeting";
      else if (has("sport", "swim", "football", "futsal", "basketball")) activity = "Sports";
      else if (has("concert", "performance", "theatre", "drama")) activity = "Concert / Performance";
      else if (has("exam")) activity = "Exam";
      else if (has("ceremony")) activity = "Ceremony";
      else if (has("study group")) activity = "Study Group";
    }
    const hc = extractNumber(raw);
    return recommendChatbot(activity, hc);
  }

  // venue capacity / "venue for N students" without explicit activity
  const hcOnly = extractNumber(raw);
  if (hcOnly && has("venue", "hall", "room", "place", "book")) {
    return recommendChatbot(null, hcOnly);
  }

  // specific venue mentioned -> describe it
  const venueHit = findVenueInText(raw);
  if (venueHit) {
    return `${venueHit.name}\n👥 Capacity: ${venueHit.capacity} students\n🛠 Facilities: ${venueHit.facilities || "-"}\n🎯 Suitable for: ${(venueHit.activities || []).join(", ") || "-"}\n⏰ Time slots: ${((venueHit.availableSlots && venueHit.availableSlots.length) ? venueHit.availableSlots : TIME_SLOTS).join(", ")}\n\nOpen the Venues tab to book it!`;
  }

  // list all venues
  if (has("list all", "all venues", "how many venues", "what venues", "show venues")) {
    return `We have ${venues.length} venues:\n` + venues.slice(0, 15).map(v => `• ${v.name} — 👥 ${v.capacity} seats`).join("\n");
  }

  // fallback
  return "Hmm, I'm not sure I understood that. 🤔 I can help you with:\n\n• Venue recommendations — e.g. \"I need a venue for 100 students for a workshop\"\n• Venue details — capacity, facilities, time slots\n• Your bookings and how to book\n• Joining events\n\nWhat are you looking for?";
}

/* ---------- helpers ---------- */
function findVenueInText(raw){
  const m = raw.toLowerCase();
  let best = null;
  for (const v of venues) {
    const name = v.name.toLowerCase();
    // match full name, or a distinctive part (DTC, Makerspace, Cube Room…)
    if (m.includes(name) || m.includes(name.split("(")[0].trim()) && name.includes("(")) { best = v; break; }
  }
  if (best) return best;
  // short aliases
  const aliases = [["dtc", "Dewan Tunku Canselor"], ["dewan", "Dewan"], ["auditorium", "Auditorium"], ["cube", "Cube"], ["makerspace", "Makerspace"], ["pool", "Pool"], ["futsal", "Futsal"], ["basketball", "Basketball"], ["field", "Field"], ["stadium", "Stadium"], ["theatre", "Theatre"], ["meeting room", "Meeting Room"], ["lecture hall", "Lecture Hall"], ["senduduk", "Senduduk"], ["rumah universiti", "Rumah Universiti"]];
  for (const [k, namePart] of aliases) {
    if (m.includes(k)) {
      const hit = venues.find(v => v.name.toLowerCase().includes(namePart.toLowerCase()));
      if (hit) return hit;
    }
  }
  return null;
}
function extractNumber(raw){
  const words = raw.toLowerCase().split(/[^a-z0-9]+/);
  const nums = words.map(w => parseInt(w, 10)).filter(n => !isNaN(n) && n > 0 && n < 5000);
  // also "100+" style or plain digits
  return nums.length ? Math.max(...nums) : 0;
}
function recommendChatbot(activity, hc){
  const matches = venues.filter(v =>
    (!activity || (v.activities || []).includes(activity)) &&
    (!hc || v.capacity >= hc)
  ).sort((a, b) => a.capacity - b.capacity); // smallest venue that fits = best match
  if (!matches.length) {
    return "I couldn't find a venue matching that. 🙁 Try a smaller headcount or a different activity type.";
  }
  const best = matches.slice(0, 3);
  let out = hc
    ? (activity ? `For ${activity} with ~${hc} students, I'd suggest: 🤖\n` : `For ~${hc} students, I'd suggest: 🤖\n`)
    : (activity ? `For ${activity}, I'd suggest: 🤖\n` : "Here are some venues: 🤖\n");
  out += best.map((v, i) =>
    `${i === 0 ? "⭐" : "•"} ${v.name} — 👥 ${v.capacity} seats, 🛠 ${v.facilities || "-"}, ⏰ ${((v.availableSlots && v.availableSlots.length) ? v.availableSlots.length : 5)} slot(s)`
  ).join("\n");
  out += "\n\nOpen the Venues tab and click the venue to book a time slot. Want more details on any of these? Just ask!";
  return out;
}

/* ---------- Events I'm Organizing ---------- */
function renderMyOrganizing(){
  if (!session) { $("myOrganizingCard").style.display = "none"; return; }
  const organized = bookings.filter(b =>
      b.requesterEmail === session.email &&
      (b.status||"").toLowerCase() !== "rejected"
    ).sort((a,b) => (a.date + a.slot).localeCompare(b.date + b.slot));
  $("myOrganizingCard").style.display = "block";
  $("myOrganizingList").innerHTML = organized.length ? organized.map(b => {
    const v = venueById(b.venueId);
    const going = joinedCount(b.id);
    const limit = b.paxLimit || b.headcount;
    let paymentLine = "";
    if (b.paymentRequired) {
      const parts = b.participants || [];
      const paidCount = parts.filter(p => (p.paymentStatus || "") === "paid").length;
      const submittedCount = parts.filter(p => (p.paymentStatus || "") === "submitted").length;
      paymentLine = `<p class="hint" style="color:var(--warning); margin-top:6px">RM ${(b.fee||0).toFixed(2)} | ${paidCount} paid${submittedCount ? " | " + submittedCount + " waiting" : ""}</p>
        <button class="btn sm secondary" style="margin-top:6px" onclick="openPaymentTracker(${b.id})">Track payments</button>`;
    }
    return `<div class="rec-card">
      <h3>${b.eventName}${b.paymentRequired ? ' <span class="badge" style="background:var(--warning-light); color:var(--warning)">RM ' + (b.fee||0).toFixed(2) + '</span>' : ""}</h3>
      <p class="hint" style="margin-top:0">${prettyDate(b.date)} | ${b.slot} | ${v ? v.name : "?"}</p>
      <p class="hint">${going} of ${limit} places taken | <span class="badge ${(b.status||"").toLowerCase()}">${b.status}</span></p>
      ${paymentLine}
      <button class="btn sm secondary" style="margin-top:8px" onclick="toggleParticipantsTable(${b.id})">📋 View participant list (${going})</button>
      <div id="participantsTable-${b.id}" style="display:none; margin-top:10px">${buildOrganizerParticipantsTable(b)}</div>
    </div>`;
  }).join("") : '<div class="empty">You have not organized any events yet. Book a venue from the Venues tab!</div>';
}

/* ---------- organizer: participant list table ---------- */
function toggleParticipantsTable(bookingId){
  const wrap = document.getElementById("participantsTable-" + bookingId);
  if (!wrap) return;
  const showing = wrap.style.display !== "none";
  wrap.style.display = showing ? "none" : "block";
  if (!showing) {
    const b = bookings.find(x => x.id === bookingId);
    if (b) wrap.innerHTML = buildOrganizerParticipantsTable(b);
  }
}
function buildOrganizerParticipantsTable(b){
  const parts = b.participants || [];
  if (!parts.length) return '<div class="empty">No participants have joined yet.</div>';
  // team events: group rows by team; normal events: one plain table
  if (b.teamEvent) {
    const teams = b.teams || [];
    const withTeam = new Set(teams.flatMap(t => (t.members || []).map(m => m.email)));
    let rows = teams.map((t, i) => {
      const members = (t.members || []).map(m => parts.find(p => p.email === m.email)).filter(Boolean);
      const memberRows = members.map(m => orgPartRow(m, "Team " + String.fromCharCode(65 + (i % 26)) + " (" + t.code + ")")).join("");
      return memberRows ? `<tr><td colspan="5" style="background:var(--primary-light); font-weight:700">Team ${String.fromCharCode(65 + (i % 26))} — ${t.code} (${members.length}/${b.teamSize})</td></tr>${memberRows}` : "";
    }).join("") + parts.filter(p => !withTeam.has(p.email)).map(p => orgPartRow(p, "-")).join("");
    return `<table><tr><th>#</th><th>Participant</th><th>Course</th><th>Team</th><th>Payment</th></tr>${rows}</table>`;
  }
  let counter = 0;
  const rows = parts.map(p => `<tr><td>${++counter}</td><td><b>${p.name}</b><br><small style="color:var(--gray-500)">${p.email}</small></td><td><small>${p.course || "-"}</small><br><small style="color:var(--gray-500)">${p.year || ""}</small></td><td><small>${p.contact || "-"}</small></td><td>${badgeForPayment(p.paymentStatus)}</td></tr>`).join("");
  return `<table><tr><th>#</th><th>Participant</th><th>Course / Year</th><th>Contact</th><th>Payment</th></tr>${rows}</table>`;
}
function orgPartRow(p, teamCell){
  const receiptImg = p.receipt ? `<br><img src="/${p.receipt}" alt="receipt" onclick="openReceiptFull('${p.receipt}')" style="max-width:80px; max-height:80px; object-fit:cover; border-radius:6px; border:1px solid var(--gray-200); margin-top:4px; cursor:zoom-in">` : "";
  return `<tr>
    <td><b>${p.name}</b><br><small style="color:var(--gray-500)">${p.email}</small>${p.paymentNote ? `<br><small style="color:var(--gray-500)">Ref: ${p.paymentNote}</small>` : ""}${p.receipt ? receiptImg : ""}</td>
    <td><small>${p.course || "-"}${p.year ? " · " + p.year : ""}</small><br><small style="color:var(--gray-500)">${p.contact || ""}</small></td>
    <td>${teamCell}</td>
    <td>${badgeForPayment(p.paymentStatus)}</td>
  </tr>`;
}
function badgeForPayment(st){
  if (st === "paid") return '<span class="badge approved" style="text-transform:none">Paid</span>';
  if (st === "submitted") return '<span class="badge pending" style="text-transform:none">Awaiting confirm</span>';
  if (st === "rejected") return '<span class="badge rejected" style="text-transform:none">Rejected</span>';
  return '<span class="badge" style="text-transform:none; background:var(--gray-200); color:var(--gray-700)">Not paid</span>';
}

/* ---------- calendar ---------- */
function calMove(delta){
  calMonth += delta;
  if (calMonth > 12) { calMonth = 1; calYear++; }
  if (calMonth < 1) { calMonth = 12; calYear--; }
  renderCalendar();
}
function renderCalendar(){
  const now = new Date();
  if (!calYear) { calYear = now.getFullYear(); calMonth = now.getMonth() + 1; }
  $("calTitle").textContent = new Date(calYear, calMonth-1, 1).toLocaleDateString(undefined, { month: "long", year: "numeric" });
  const first = new Date(calYear, calMonth-1, 1);
  const startDow = (first.getDay() + 6) % 7; // Monday first
  const daysInMonth = new Date(calYear, calMonth, 0).getDate();
  const cells = [];
  // previous month padding
  const prevDays = new Date(calYear, calMonth-1, 0).getDate();
  for (let i = startDow - 1; i >= 0; i--) cells.push({ d: prevDays - i, other: true });
  for (let d = 1; d <= daysInMonth; d++) cells.push({ d, other: false, key: `${calYear}-${String(calMonth).padStart(2,'0')}-${String(d).padStart(2,'0')}` });
  while (cells.length % 7 !== 0) {
    const n = cells.length % 7;
    cells.push({ d: cells.length - daysInMonth - startDow + 1, other: true });
  }
  const dows = ["Mon","Tue","Wed","Thu","Fri","Sat","Sun"];
  const html = dows.map(d => `<div class="cal-dow">${d}</div>`).join("") + cells.map(c => {
    if (c.other) return `<div class="cal-day other"><strong>${c.d}</strong></div>`;
    // MY calendar: only events I'm organizing (indigo) or attending (green) —
    // other people's events I'm not part of never show here
    const evs = bookings.filter(b =>
      b.date === c.key &&
      (b.status||"").toLowerCase() !== "rejected" &&
      session && (
        (session.role === "ADMIN" ? false : b.requesterEmail === session.email) ||  // organizing
        isJoined(b.id)                                                              // attending
      )
    );
    const isToday = c.key === todayStr();
    // styling: indigo for events I organize, green (approved) for those I attend
    const showEvs = evs.slice(0, 3).map(e => ({
      ...e,
      joined: !!(session && e.requesterEmail === session.email)
    }));
    return `<div class="cal-day ${isToday?'today':''}" onclick="openDayDetail('${c.key}')">
      <strong>${c.d}</strong>
      ${showEvs.map(e => `<div class="cal-event ${e.joined ? 'joined' : (e.status||'').toLowerCase()}">${e.slot.startsWith('08')?'08':e.slot.split('-')[0]} ${e.eventName}</div>`).join("")}
      ${evs.length > 3 ? `<div class="hint">+${evs.length-3} more</div>` : ""}
    </div>`;
  }).join("");
  $("calGrid").innerHTML = html;
}
function openDayDetail(date){
  // same filter as the grid: my organized + my attended events only
  const evs = bookings.filter(b =>
    b.date === date &&
    (b.status||"").toLowerCase() !== "rejected" &&
    session && (
      (session.role === "ADMIN" ? false : b.requesterEmail === session.email) ||
      isJoined(b.id)
    )
  );
  const venueNames = evs.map(e => {
    const v = venueById(e.venueId);
    const joined = session && isJoined(e.id);
    const organizing = session && e.requesterEmail === session.email;
    // colour-code the popup like the calendar grid: indigo = organizing, green = attending
    const colorTag = organizing
      ? '<span class="badge" style="text-transform:none; background:var(--primary-light); color:var(--primary-dark)">🟪 You are organizing</span>'
      : '<span class="badge approved" style="text-transform:none">🟩 You are attending</span>';
    return `<div class="rec-card">${colorTag}
      <h3 style="margin-top:6px">${e.eventName}</h3>
      <p class="hint" style="margin-top:0">${v ? v.name : "?"} · ${e.slot} · 👥 ${e.headcount} · ${e.organizer} · <span class="badge ${(e.status||'').toLowerCase()}">${e.status}</span></p>
      ${(e.status||"").toLowerCase() === "approved" && !(session && session.role === "ADMIN") && !organizing ? (joined
        ? '<button class="btn sm danger" onclick="openLeaveModal(' + e.id + ')">✓ Going — request to leave</button>'
        : '<button class="btn sm success" onclick="openJoinModal(' + e.id + ')">🙌 Participate</button>') : ""}
    </div>`;
  }).join("") || '<div class="empty">No events booked this day.</div>';
  openModal(`
    <h2>${prettyDate(date)}</h2>
    ${venueNames}
    <p class="hint">Tip: open a venue from the Venues tab and click a free slot to book this day.</p>
    <button class="btn secondary" onclick="closeModal()">Close</button>
  `);
}

/* ---------- my bookings ---------- */
function renderMyBookings(){
  // booking requests you submitted (organized) — payment tracking lives in
  // "Events I'm Organizing" and "Events I'm Attending" on the Discover page
  const mine = bookings.filter(b =>
      b.organizer === user ||
      (session && b.requesterEmail === session.email)
    ).sort((a,b) => b.createdAt - a.createdAt);
  $("myBookingsTable").innerHTML = (mine.length ? `
    <table><tr><th>Event</th><th>Venue</th><th>When</th><th>Status</th><th>Venue fee</th><th></th></tr>
    ${mine.map(b => {
      const v = venueById(b.venueId);
      const unreadAdmin = b.chat ? b.chat.filter(m => m.from === "admin").length : 0;
      return `<tr>
        <td>${b.eventName}<br><small style="color:var(--gray-500)">${b.activity} · 👥 ${b.headcount}</small>
          ${b.reason ? `<div class="reason-block">💬 <b>Your reason:</b> ${b.reason}</div>` : ""}</td>
        <td>${v ? v.name : "?"}</td>
        <td>${prettyDate(b.date)}<br><small>${b.slot}</small></td>
        <td><span class="badge ${(b.status||"").toLowerCase()}">${b.status}</span></td>
        <td>${renderRentCell(b)}</td>
        <td>${(b.status||"").toLowerCase() === "pending" ? `<button class="btn sm danger" onclick="cancelBooking(${b.id})">Cancel</button>` : ""}
          ${(b.status||"").toLowerCase() !== "rejected" ? `<button class="btn sm secondary" onclick="openEditBookingModal(${b.id})">✏️ Edit</button>` : ""}
          <button class="btn sm secondary" onclick="openChatModal(${b.id}, 'student')">💬 Admin chat${unreadAdmin ? ` (${unreadAdmin})` : ""}</button></td>
      </tr>`;
    }).join("")}</table>` : '<div class="empty">You have no booking requests yet.</div>');
}
/* venue rental cell in My Bookings (after Status) — mirrors the event payment
 * system: renter uploads receipt + reference, admin confirms */
function renderRentCell(b){
  if (!b.rentRequired) return '<small style="color:var(--gray-500)">Free</small>';
  const st = b.rentStatus || "pending";
  if (st === "paid") return `RM ${(b.rentFee || 0).toFixed(2)}<br><small style="color:var(--success)">✅ Paid</small>`;
  if (st === "submitted") return `RM ${(b.rentFee || 0).toFixed(2)}<br><small style="color:var(--warning)">⏳ Waiting for admin</small>`;
  if (st === "rejected") return `RM ${(b.rentFee || 0).toFixed(2)}<br><small style="color:var(--danger)">❌ Rejected — ${rentDeadlineText(b)}</small><br><button class="btn sm success" onclick="openRentSubmit(${b.id})">Re-upload receipt</button>`;
  return `RM ${(b.rentFee || 0).toFixed(2)}<br><button class="btn sm success" onclick="openRentSubmit(${b.id})">I have paid</button>`;
}
function openRentSubmit(bookingId){
  const b = bookings.find(x => x.id === bookingId);
  if (!b) return;
  openModal(`
    <h2>Submit venue fee payment for "${b.eventName}"</h2>
    <p class="hint" style="margin-top:0">Venue fee: <b>RM ${(b.rentFee || 0).toFixed(2)}</b> for this booking</p>
    ${b.rentInfo ? `<div class="reason-block">💵 <b>How to pay:</b><br>${b.rentInfo}</div>` : ""}
    <label>Payment reference (receipt number / transaction ID) — required</label>
    <input id="rentNote" placeholder="e.g. DuitNow receipt 8837192">
    <label>Receipt image (screenshot of your payment) — required</label>
    <input id="rentReceipt" type="file" accept="image/png,image/jpeg,image/gif" onchange="previewRentReceipt()">
    <img id="rentReceiptPreview" style="display:none; max-width:100%; max-height:200px; border-radius:8px; margin-top:8px" alt="receipt preview">
    ${b.receipt ? `<p class="hint">📎 A receipt image is already uploaded — submitting again will replace it.</p>` : ""}
    <button class="btn success" onclick="submitRent(${bookingId})">📨 Submit payment</button>
    <button class="btn secondary" onclick="closeModal()">Cancel</button>
  `);
}
function previewRentReceipt(){
  const fileInput = $("rentReceipt");
  const preview = $("rentReceiptPreview");
  if (fileInput.files && fileInput.files[0]) {
    const r = new FileReader();
    r.onload = () => { preview.src = r.result; preview.style.display = "block"; };
    r.readAsDataURL(fileInput.files[0]);
  } else {
    preview.style.display = "none";
  }
}
async function submitRent(bookingId){
  const note = $("rentNote").value.trim();
  const fileInput = $("rentReceipt");
  const hasFile = !!(fileInput.files && fileInput.files[0]);
  if (!note) { toast("Please enter your payment reference (receipt number)."); return; }
  if (!hasFile) { toast("Please upload your receipt image (screenshot of your payment)."); return; }
  try {
    const dataUrl = await new Promise((resolve, reject) => {
      const r = new FileReader();
      r.onload = () => resolve(r.result);
      r.onerror = reject;
      r.readAsDataURL(fileInput.files[0]);
    });
    await api("/api/rent/receipt", { bookingId, email: session.email, data: dataUrl });
    await api("/api/rent/mark", { bookingId, email: session.email, action: "submitted", note });
    await refreshState();
    notifyUser(`Venue fee payment submitted for "${bookings.find(x => x.id === bookingId).eventName}" — waiting for the admin to confirm.`);
    toast("Rental payment submitted — the admin will confirm it.");
    closeModal(); renderMyBookings(); renderBell();
  } catch (e) { toast(e.message); }
}
/* payment cell in My Bookings:
 * - paid events the ORGANIZER owns -> summary + link to the tracking table
 * - paid events the STUDENT joined  -> their own payment status + submit button */
function renderPaymentCell(b){
  if (!b.paymentRequired) return '<small style="color:var(--gray-500)">Free event</small>';
  const parts = b.participants || [];
  const paidCount = parts.filter(p => (p.paymentStatus || "") === "paid").length;
  const submittedCount = parts.filter(p => (p.paymentStatus || "") === "submitted").length;
  const isMyEvent = session && b.requesterEmail === session.email;
  if (isMyEvent) {
    // payment summary only here — the Track payments button lives in
    // "Events I'm Organizing" on the Discover page
    return `RM ${(b.fee || 0).toFixed(2)}<br>
      <small style="color:var(--success)">✅ ${paidCount} paid</small>
      ${submittedCount ? `<br><small style="color:var(--warning)">⏳ ${submittedCount} waiting</small>` : ""}`;
  }
  const me = parts.find(p => session && p.email === session.email);
  if (!me) return `RM ${(b.fee || 0).toFixed(2)}<br><small style="color:var(--gray-500)">Not joined</small>`;
  const st = me.paymentStatus || "pending";
  if (st === "paid") return `RM ${(b.fee || 0).toFixed(2)}<br><small style="color:var(--success)">✅ Paid</small>`;
  if (st === "submitted") return `RM ${(b.fee || 0).toFixed(2)}<br><small style="color:var(--warning)">⏳ Waiting for organizer</small>`;
  if (st === "rejected") return `RM ${(b.fee || 0).toFixed(2)}<br><small style="color:var(--danger)">❌ Rejected — ${paymentDeadlineText(me)}</small><br><button class="btn sm success" onclick="openPaymentSubmit(${b.id})">💰 Re-upload receipt</button>`;
  return `RM ${(b.fee || 0).toFixed(2)}<br><button class="btn sm success" onclick="openPaymentSubmit(${b.id})">💰 I have paid</button>`;
}
function paymentDeadlineText(me){
  // 24h re-submission window after a rejected payment
  const rejectedAt = me && me.paymentRejectedAt ? Number(me.paymentRejectedAt) : 0;
  if (!rejectedAt) return "24 hours";
  const left = rejectedAt + 24 * 60 * 60 * 1000 - Date.now();
  if (left <= 0) return "expired";
  const hrs = Math.floor(left / (60 * 60 * 1000));
  const mins = Math.floor((left % (60 * 60 * 1000)) / (60 * 1000));
  return hrs > 0 ? `${hrs}h ${mins}m left` : `${mins}m left`;
}
function openPaymentSubmit(bookingId){
  const b = bookings.find(x => x.id === bookingId);
  if (!b) return;
  const me = (b.participants || []).find(p => session && p.email === session.email);
  const rejectedBlock = (me && me.paymentStatus === "rejected") ? `
    <div class="reason-block" style="background:var(--danger-light); color:#991b1b; margin-top:12px">
      ❌ <b>Your previous payment was rejected by the organizer.</b>
      <div style="margin-top:4px">⏰ You have <b>${paymentDeadlineText(me)}</b> to re-upload your receipt.</div>
      <div class="hint" style="color:#991b1b">After the deadline you'll be automatically removed from this event so another student can take the seat.</div>
    </div>` : "";
  openModal(`
    <h2>💰 Submit payment for "${b.eventName}"</h2>
    <p class="hint" style="margin-top:0">Fee: <b>RM ${(b.fee || 0).toFixed(2)}</b> per participant</p>
    ${b.paymentInfo ? `<div class="reason-block">💵 <b>How to pay:</b><br>${b.paymentInfo}</div>` : ""}
    ${rejectedBlock}
    <label>Payment reference (receipt number / transaction ID) — required</label>
    <input id="payNote" placeholder="e.g. DuitNow receipt 8837192">
    <label>Receipt image (screenshot of your payment) — required</label>
    <input id="payReceipt" type="file" accept="image/png,image/jpeg,image/gif" onchange="previewReceipt()">
    <img id="payReceiptPreview" style="display:none; max-width:100%; max-height:200px; border-radius:8px; margin-top:8px" alt="receipt preview">
    ${me && me.receipt ? `<p class="hint">📎 A receipt image is already uploaded — submitting again will replace it. You still need to pick the image file again.</p>` : ""}
    <button class="btn success" onclick="submitPayment(${bookingId})">📨 Submit payment</button>
    <button class="btn secondary" onclick="closeModal()">Cancel</button>
  `);
}
function previewReceipt(){
  const fileInput = $("payReceipt");
  const preview = $("payReceiptPreview");
  if (fileInput.files && fileInput.files[0]) {
    const r = new FileReader();
    r.onload = () => { preview.src = r.result; preview.style.display = "block"; };
    r.readAsDataURL(fileInput.files[0]);
  } else {
    preview.style.display = "none";
  }
}
async function submitPayment(bookingId){
  const note = $("payNote").value.trim();
  const fileInput = $("payReceipt");
  const hasFile = !!(fileInput.files && fileInput.files[0]);
  // both the reference number AND the receipt image are required
  if (!note) { toast("Please enter your payment reference (receipt number)."); return; }
  if (!hasFile) { toast("Please upload your receipt image (screenshot of your payment)."); return; }
  try {
    // upload the receipt image first
    const dataUrl = await new Promise((resolve, reject) => {
      const r = new FileReader();
      r.onload = () => resolve(r.result);
      r.onerror = reject;
      r.readAsDataURL(fileInput.files[0]);
    });
    await api("/api/payment/receipt", { bookingId, email: session.email, data: dataUrl });
    await api("/api/payment/mark", { bookingId, email: session.email, action: "submitted", note });
    await refreshState();
    notifyUser(`💰 Payment submitted for "${bookings.find(x => x.id === bookingId).eventName}" — waiting for the organizer to confirm.`);
    toast("Payment submitted — the organizer will confirm it.");
    closeModal(); renderMyBookings(); renderDiscover(); renderBell();
  } catch (e) { toast(e.message); }
}
function openPaymentTracker(bookingId){
  const b = bookings.find(x => x.id === bookingId);
  if (!b) return;
  const parts = b.participants || [];
  const badge = st => {
    if (st === "paid") return '<span class="badge approved" style="text-transform:none">✅ Paid</span>';
    if (st === "submitted") return '<span class="badge pending" style="text-transform:none">⏳ Submitted</span>';
    if (st === "rejected") return '<span class="badge" style="text-transform:none; background:var(--danger-light); color:var(--danger)">❌ Rejected</span>';
    return '<span class="badge" style="text-transform:none; background:var(--gray-200); color:var(--gray-700)">Not paid</span>';
  };
  const partRow = (p, teamCodeCol) => `<tr>
    <td>${p.name}<br><small style="color:var(--gray-500)">${p.email}</small>
      ${p.paymentNote ? `<br><small style="color:var(--gray-500)">🧾 Ref: ${p.paymentNote}</small>` : ""}
      ${(p.paymentStatus || "") === "rejected" ? `<br><small style="color:var(--danger)">⏰ ${paymentDeadlineText(p)} to re-submit</small>` : ""}
      ${p.receipt ? `<br><img src="/${p.receipt}" alt="receipt" onclick="openReceiptFull('${p.receipt}')" style="max-width:90px; max-height:90px; object-fit:cover; border-radius:6px; border:1px solid var(--gray-200); margin-top:4px; cursor:zoom-in">` : ""}</td>
    <td>${p.course || "-"}</td>
    <td>${teamCodeCol}</td>
    <td>${badge(p.paymentStatus || "pending")}</td>
    <td>${(p.paymentStatus || "") === "submitted" ? `
      <button class="btn sm success" onclick="confirmPayment(${b.id}, '${p.email}', true)">✓ Confirm</button>
      <button class="btn sm danger" onclick="confirmPayment(${b.id}, '${p.email}', false)">✕ Reject</button>` : ""}</td>
  </tr>`;
  let rows;
  if (b.teamEvent) {
    // group participants by team: one section per team with its roster
    const teams = b.teams || [];
    const withTeam = new Set(teams.flatMap(t => (t.members || []).map(m => m.email)));
    rows = teams.map((t, i) => {
      const members = (t.members || []).map(m => parts.find(p => p.email === m.email)).filter(Boolean);
      const memberRows = members.map(m => partRow(m, `<b>${t.code}</b> · Team ${String.fromCharCode(65 + (i % 26))} (${members.length}/${b.teamSize})`)).join("");
      return memberRows
        ? `<tr><td colspan="5" style="background:var(--primary-light); color:var(--primary-dark); font-weight:700">👥 Team ${String.fromCharCode(65 + (i % 26))} — code ${t.code} (${members.length}/${b.teamSize} members)</td></tr>${memberRows}`
        : "";
    }).join("") + parts.filter(p => !withTeam.has(p.email)).map(p => partRow(p, "-")).join("");
  } else {
    rows = parts.map(p => partRow(p, "-")).join("");
  }
  const total = parts.filter(p => (p.paymentStatus || "") === "paid").length * (b.fee || 0);
  const teamHeader = b.teamEvent ? "<th>Team</th>" : "";
  openModal(`
    <h2>💰 Payment tracking — "${b.eventName}"</h2>
    <p class="hint" style="margin-top:0">Fee: RM ${(b.fee || 0).toFixed(2)} per participant · Collected so far: <b>RM ${total.toFixed(2)}</b> (${parts.filter(p => (p.paymentStatus||"") === "paid").length}/${parts.length} paid)${b.teamEvent ? ` · Teams of ${b.teamSize}` : ""}</p>
    ${parts.length ? `<table><tr><th>Participant</th><th>Course</th>${teamHeader}<th>Payment</th><th></th></tr>${rows}</table>`
      : '<div class="empty">No participants have joined yet.</div>'}
    <p class="hint">Verify the participant's receipt image and reference number, then click ✓ Confirm. Click a receipt thumbnail to view it full size.</p>
    <button class="btn secondary" onclick="closeModal()">Close</button>
  `);
}
async function confirmPayment(bookingId, participantEmail, confirm){
  try {
    await api("/api/payment/confirm", { bookingId, organizerEmail: session.email, participantEmail, confirm: confirm ? "true" : "false" });
    await refreshState();
    toast(confirm ? "Payment confirmed." : "Payment rejected — participant is marked as not paid.");
    openPaymentTracker(bookingId);
    renderMyBookings();
  } catch (e) { toast(e.message); }
}
function openReceiptFull(receiptPath){
  // show the receipt full-size in a modal instead of opening a new tab
  // (some embedded browsers block new tabs)
  openModal(`
    <h2>🧾 Receipt</h2>
    <img src="/${receiptPath}" alt="receipt" style="width:100%; border-radius:8px; border:1px solid var(--gray-200)">
    <p class="hint">Reference and details are in the payment tracker.</p>
    <button class="btn secondary" onclick="closeModal()">Close</button>
  `);
}

async function cancelBooking(id){
  const b = bookings.find(x => x.id === id);
  if (!b) return;
  if (!confirm('Cancel this booking request?')) return;
  try {
    await api("/api/bookings/cancel", { id, requesterEmail: session ? session.email : "" });
    await refreshState();
    const v = venueById(b.venueId);
    notify(`❌ Cancelled request: "${b.eventName}" at ${v ? v.name : "?"} on ${prettyDate(b.date)}.`);
    renderMyBookings(); renderBell();
  } catch (e) { toast(e.message); }
}

/* ---------- edit booking details ---------- */
function openEditBookingModal(id){
  const b = bookings.find(x => x.id === id);
  if (!b) return;
  const v = venueById(b.venueId);
  const opts = ACTIVITY_TYPES.map(t => `<option value="${t}" ${t === b.activity ? "selected" : ""}>${t}</option>`).join("");
  openModal(`
    <h2>✏️ Edit "${b.eventName}"</h2>
    <p class="hint">${v ? v.name : "?"} · ${prettyDate(b.date)} ${b.slot} · <span class="badge ${(b.status||"").toLowerCase()}">${b.status}</span></p>
    <label>Event name</label>
    <input id="ebfName" value="${b.eventName.replace(/"/g, "&quot;")}">
    <label>Activity type</label>
    <select id="ebfActivity">${opts}</select>
    <label>Booked by</label>
    <input id="ebfOrganizer" value="${(b.organizer||"").replace(/"/g, "&quot;")}">
    <label>Contact number</label>
    <input id="ebfContact" type="tel" value="${b.contact || ""}">
    <label>Participant limit (how many students can join)</label>
    <input id="ebfPaxLimit" type="number" min="1" value="${b.paxLimit || b.headcount}">
    <label>Why do you need this venue?</label>
    <textarea id="ebfReason" rows="3">${b.reason || ""}</textarea>
    <p class="hint">Note: participant limit can't be lower than students already joined (${(b.participants||[]).length} going).</p>
    <button class="btn" onclick="submitBookingEdit(${b.id})">💾 Save Changes</button>
    <button class="btn secondary" onclick="closeModal()">Cancel</button>
  `);
}
async function submitBookingEdit(id){
  const b = bookings.find(x => x.id === id);
  if (!b) return;
  const name = $("ebfName").value.trim();
  const activity = $("ebfActivity").value;
  const org = $("ebfOrganizer").value.trim();
  const contact = $("ebfContact").value.trim();
  const paxLimit = parseInt($("ebfPaxLimit").value, 10);
  const reason = $("ebfReason").value.trim();
  if (!name) { toast("Please enter an event name."); return; }
  if (!org) { toast("Please write who is booking this place."); return; }
  if (!contact) { toast("Please enter a contact number."); return; }
  if (!/^[0-9+()\-.\s]{7,}$/.test(contact)) { toast("Contact number looks invalid (e.g. 012-345 6789)."); return; }
  if (!paxLimit || paxLimit < 1) { toast("Please set a participant limit for joining students."); return; }
  const joined = (b.participants || []).length;
  if (paxLimit < joined) { toast(`Participant limit can't be lower than the ${joined} students already joined.`); return; }
  try {
    await api("/api/bookings/update", { id, eventName: name, activity, organizer: org, contact, headcount: paxLimit, paxLimit, reason });
    await refreshState();
    toast("Booking updated.");
    notify(`✏️ Booking "${name}" was updated.`);
    closeModal(); renderMyBookings(); renderBell();
  } catch (e) {
    toast(e.message);
  }
}

/* ---------- admin ---------- */
async function renderAdmin(){
  const pending = bookings.filter(b => (b.status||"").toLowerCase() === "pending").sort((a,b) => a.createdAt - b.createdAt);
  const decided = bookings.filter(b => (b.status||"").toLowerCase() !== "pending").sort((a,b) => b.createdAt - a.createdAt).slice(0, 20);

  // "Venue fee" payment tracking column (after Status) — shows the payment
  // state and receipt; the booking Approve/Reject buttons in the actions
  // column work the same as free venues (blocked until the fee is accepted)
  const rentCell = b => {
    if (!b.rentRequired) return '<small style="color:var(--gray-500)">Free</small>';
    const st = b.rentStatus || "pending";
    const fee = `RM ${(b.rentFee || 0).toFixed(2)}<br>`;
    const ref = b.rentNote ? `<small style="color:var(--gray-500)">🧾 ${b.rentNote}</small><br>` : "";
    const receipt = b.rentReceipt ? `<img src="/${b.rentReceipt}" alt="receipt" onclick="openReceiptFull('${b.receipt || b.rentReceipt}')" style="max-width:70px; max-height:70px; object-fit:cover; border-radius:6px; border:1px solid var(--gray-200); margin-top:4px; cursor:zoom-in">` : "";
    if (st === "paid") return `${fee}<span class="badge approved" style="text-transform:none">✅ Fee paid</span>${receipt ? "<br>" + receipt : ""}`;
    if (st === "rejected") return `${fee}<span class="badge" style="text-transform:none; background:var(--danger-light); color:var(--danger)">❌ Rejected</span><br><small style="color:var(--danger)">${rentDeadlineText(b)}</small><br><small style="color:var(--gray-500)">Renter may re-upload once</small>${receipt ? "<br>" + receipt : ""}`;
    if (st === "submitted") return `${fee}${ref}${receipt ? receipt + "<br>" : ""}<span class="badge pending" style="text-transform:none">⏳ Submitted</span>`;
    // not paid yet
    return `${fee}<span class="badge" style="text-transform:none; background:var(--warning-light); color:var(--warning)">💰 Not paid</span>`;
  };

  const row = b => {
    const v = venueById(b.venueId);
    const requester = b.requesterEmail ? `${b.organizer} (${b.requesterEmail})` : b.organizer;
    const contactLine = b.contact ? `<small style="color:var(--gray-700)">📞 ${b.contact}</small><br>` : "";
    // locked only while the organizer hasn't paid (or hasn't submitted the
    // receipt yet); once the receipt is submitted the admin can approve —
    // approving also accepts the payment
    const rentUnpaid = b.rentRequired && (b.rentStatus || "") === "pending";
    return `<tr>
      <td>${b.eventName}<br><small style="color:var(--gray-500)">${b.activity} · 👥 ${b.headcount}</small><br>
        <small style="color:var(--primary-dark)">👤 ${requester}</small><br>
        ${contactLine}
        ${b.reason ? `<div class="reason-block">💬 <b>Reason:</b> ${b.reason}</div>` : ""}
        <button class="btn sm secondary" onclick="openChatModal(${b.id}, 'admin')">💬 Chat${b.chat && b.chat.length ? ` (${b.chat.length})` : ""}</button>
      </td>
      <td>${v ? v.name : "?"}</td>
      <td>${prettyDate(b.date)}<br><small>${b.slot}</small></td>
      <td><span class="badge ${(b.status||"").toLowerCase()}">${b.status}</span></td>
      <td>${rentCell(b)}</td>
      ${(b.status||"").toLowerCase() === "pending" ? `
        <td>${rentUnpaid
          ? `<button class="btn sm" disabled style="opacity:0.55; cursor:not-allowed" title="Accept the fee payment first">🔒 ✓ Approve</button>`
          : `<button class="btn sm success" onclick="decide(${b.id},'approved')">✓ Approve</button>`}
        <button class="btn sm danger" onclick="decide(${b.id},'rejected')">✕ Reject</button></td>` : `<td></td>`}
    </tr>`;
  };

  $("adminTable").innerHTML = `
    <h3>Pending requests (${pending.length})</h3>
    ${pending.length ? `<table><tr><th>Event</th><th>Venue</th><th>When</th><th>Status</th><th>Venue fee</th><th></th></tr>${pending.map(row).join("")}</table>` : '<div class="empty">Nothing pending. 🎉</div>'}
    <h3 style="margin-top:20px">Recent decisions</h3>
    ${decided.length ? `<table><tr><th>Event</th><th>Venue</th><th>When</th><th>Status</th><th>Venue fee</th><th></th></tr>${decided.map(row).join("")}</table>` : '<div class="empty">No decisions yet.</div>'}
  `;
}
function rentDeadlineText(b){
  // 24h re-submission window after the admin rejects a rental payment
  const rejectedAt = b && b.rentRejectedAt ? Number(b.rentRejectedAt) : 0;
  if (!rejectedAt) return "24 hours";
  const left = rejectedAt + 24 * 60 * 60 * 1000 - Date.now();
  if (left <= 0) return "expired";
  const hrs = Math.floor(left / (60 * 60 * 1000));
  const mins = Math.floor((left % (60 * 60 * 1000)) / (60 * 1000));
  return hrs > 0 ? `⏰ ${hrs}h ${mins}m left to re-submit` : `⏰ ${mins}m left to re-submit`;
}
async function confirmRent(bookingId, confirm){
  try {
    await api("/api/rent/confirm", { bookingId, confirm: confirm ? "true" : "false" });
    await refreshState();
    toast(confirm ? "Receipt accepted — booking approved automatically." : "Receipt rejected — booking rejected automatically. The renter may re-upload once.");
    renderAdmin();
  } catch (e) { toast(e.message); }
}


/* ---------- chat between requester and admin ---------- */
function openChatModal(bookingId, role){
  const b = bookings.find(x => x.id === bookingId);
  if (!b) return;
  const v = venueById(b.venueId);
  renderChatModal(bookingId, role);
}
function renderChatModal(bookingId, role){
  const b = bookings.find(x => x.id === bookingId);
  if (!b) return;
  const v = venueById(b.venueId);
  const msgs = (b.chat || []).map((m, idx) => {
    const mine = (role === "admin" && m.from === "admin") || (role === "student" && m.from === "student");
    const senderLabel = role === "admin"
      ? (m.from === "admin" ? "" : `<span class="chat-sender">Student · ${b.organizer}</span>`)
      : (m.from === "student" ? "" : `<span class="chat-sender">Staff/Admin</span>`);
    const timeStr = new Date(m.at).toLocaleTimeString([], { hour: "2-digit", minute: "2-digit" });
    const ticks = mine ? " ✓✓" : "";
    const showDay = idx === 0 || new Date(m.at).toDateString() !== new Date(b.chat[idx-1].at).toDateString();
    const dayDivider = showDay ? `<div class="chat-day-divider">${new Date(m.at).toLocaleDateString(undefined, { day: "numeric", month: "short" })}</div>` : "";
    const side = mine ? "mine" : "theirs";
    return `${dayDivider}<div class="chat-msg ${side}">${senderLabel}${m.text}<time>${timeStr}${ticks}</time></div>`;
  }).join("")
    || '<div class="empty" style="background:rgba(255,255,255,0.7); border-radius:8px;">No messages yet. Say hello! 💬</div>';
  openModal(`
    <h2>💬 ${b.eventName}</h2>
    <p class="hint" style="margin-top:0">${v ? v.name : "?"} · ${prettyDate(b.date)} ${b.slot} · <span class="badge ${(b.status||"").toLowerCase()}">${b.status}</span></p>
    ${b.reason ? `<div class="reason-block">💬 <b>Reason:</b> ${b.reason}</div>` : ""}
    <div class="chat-box" id="chatBox">${msgs}</div>
    <div class="chat-input-row">
      <input id="chatInput" placeholder="${role === "admin" ? "Reply to the requester…" : "Message the admin…"}"
             onkeydown="if(event.key==='Enter'){event.preventDefault();sendChat(${bookingId},'${role}');}">
      <button class="btn sm" title="Send" onclick="sendChat(${bookingId}, '${role}')">➤</button>
    </div>
  `);
  const box = $("chatBox"); box.scrollTop = box.scrollHeight;
}
async function sendChat(bookingId, role){
  const b = bookings.find(x => x.id === bookingId);
  const input = $("chatInput");
  const text = input.value.trim();
  if (!b || !text) return;
  try {
    await api("/api/chat", { bookingId, from: role === "admin" ? "admin" : "student", text });
    // fast path: append locally instead of re-fetching the whole state
    b.chat = b.chat || [];
    b.chat.push({ from: role === "admin" ? "admin" : "student", text, at: Date.now() });
    if (role === "admin") notifyUser(`💬 Admin replied to "${b.eventName}": "${text}"`);
    else notify(`💬 New message from ${b.organizer} about "${b.eventName}": "${text}"`);
    renderChatModal(bookingId, role); renderBell();
  } catch (e) { toast(e.message); }
}
async function decide(id, status){
  const b = bookings.find(x => x.id === id);
  if (!b) return;
  const v = venueById(b.venueId);
  try {
    await api("/api/bookings/decide", { id, approve: status === "approved" });
    await refreshState();
    if (status === "approved") notify(`✅ Approved: "${b.eventName}" — broadcast sent to all students.`);
    else notify(`❌ Rejected: "${b.eventName}".`);
    renderBell(); renderAdmin();
  } catch (e) { toast(e.message); }
}

/* ---------- manage venues ---------- */
function renderManage(){
  renderActivityChecks();
  $("manageTable").innerHTML = `
    <table><tr><th>Venue</th><th>Capacity</th><th>Activities</th><th></th></tr>
    ${venues.map(v => `<tr>
      <td>${v.name}<br><small style="color:var(--gray-500)">${v.facilities}</small></td>
      <td>${v.capacity}</td>
      <td><small>${v.activities.join(", ")}</small></td>
      <td>
        <button class="btn sm secondary" onclick="editVenue(${v.id})">Edit</button>
        <button class="btn sm danger" onclick="deleteVenue(${v.id})">Delete</button>
      </td></tr>`).join("")}</table>`;
}
function renderActivityChecks(){
  $("mvActivityChecks").innerHTML = ACTIVITY_TYPES.map(t =>
    `<label style="font-weight:400; margin:0"><input type="checkbox" value="${t}" class="mv-act"> ${t}</label>`
  ).join("");
}
async function saveVenue(){
  const name = $("mvName").value.trim();
  const cap = parseInt($("mvCapacity").value, 10);
  const facilities = $("mvFacilities").value.trim();
  const acts = [...document.querySelectorAll(".mv-act:checked")].map(c => c.value);
  if (!name) { toast("Please enter a venue name."); return; }
  if (!cap || cap < 1) { toast("Please enter a capacity."); return; }
  if (!acts.length) { toast("Pick at least one activity type."); return; }
  try {
    await api("/api/venues/add", { name, capacity: cap, facilities, activities: acts.join("|") });
    await refreshState();
    notify(`🏫 New venue added: ${name} (${cap} seats).`);
    toast("Venue added (saved to data file by the Java backend).");
    resetVenueForm(); renderManage();
  } catch (e) { toast(e.message); }
}
function editVenue(id){
  const v = venueById(id);
  $("mvName").value = v.name;
  $("mvCapacity").value = v.capacity;
  $("mvFacilities").value = v.facilities;
  document.querySelectorAll(".mv-act").forEach(c => c.checked = v.activities.includes(c.value));
  $("mvEditId").value = id;
  $("mvCancelBtn").style.display = "inline-block";
}
function resetVenueForm(){
  $("mvName").value = ""; $("mvCapacity").value = ""; $("mvFacilities").value = "";
  document.querySelectorAll(".mv-act").forEach(c => c.checked = false);
  $("mvEditId").value = "";
  $("mvCancelBtn").style.display = "none";
}
async function deleteVenue(id){
  if (!confirm("Delete this venue? (Bookings for it are kept in the data file but the venue cannot be booked again.)")) return;
  // NOTE: deletion is exposed in the UI; the Java backend keeps the audit trail in the data file
  toast("Venue deletion is disabled in the Java backend to keep the file history consistent.");
}

/* ---------- edit venue (admin) ---------- */
function renderEditVenue(){
  renderEvActivityChecks();
  renderEvSlotChecks();
  $("editVenueTable").innerHTML = `
    <table><tr><th>Venue</th><th>Capacity</th><th>Suitable activity types</th><th>Available slots</th><th>Rental fee</th><th></th></tr>
    ${venues.map(v => `<tr>
      <td>${v.name}<br><small style="color:var(--gray-500)">${v.facilities || "-"}</small></td>
      <td>${v.capacity}</td>
      <td><small>${(v.activities && v.activities.filter(a => a && a.trim()).length) ? v.activities.filter(a => a && a.trim()).join(", ") : "-"}</small></td>
      <td><small>${hasAllSlots(v) ? "All slot" : ((v.availableSlots && v.availableSlots.length) ? v.availableSlots.join(", ") : "-")}</small></td>
      <td>${v.rentRequired ? `RM ${(v.rentFee || 0).toFixed(2)}` : '<small style="color:var(--gray-500)">-</small>'}</td>
      <td><button class="btn sm secondary" onclick="startEditVenue(${v.id})">Edit</button></td>
    </tr>`).join("")}</table>`;
}
function hasAllSlots(v){
  return !!(v.availableSlots && v.availableSlots.length === TIME_SLOTS.length && TIME_SLOTS.every(s => v.availableSlots.includes(s)));
}
function renderEvActivityChecks(){
  $("evActivityChecks").innerHTML = ACTIVITY_TYPES.map(t =>
    `<label style="font-weight:400; margin:0; display:flex; flex-direction:column; align-items:center; text-align:center; gap:4px; min-width:100px"><input type="checkbox" value="${t}" class="ev-act"><span>${t}</span></label>`
  ).join("");
}
function renderEvSlotChecks(){
  $("evSlotChecks").innerHTML = TIME_SLOTS.map(s =>
    `<label style="font-weight:400; margin:0; display:flex; flex-direction:column; align-items:center; text-align:center; gap:4px; min-width:100px"><input type="checkbox" value="${s}" class="ev-slot" onchange="onEvSlotChange()"><span>${s}</span></label>`
  ).join("") +
  `<label style="font-weight:400; margin:0; display:flex; flex-direction:column; align-items:center; text-align:center; gap:4px; min-width:100px"><input type="checkbox" class="ev-slot-all" onchange="onEvAllSlotChange(this)"><span><b>All slot</b></span></label>`;
}
function onEvAllSlotChange(allBox){
  // ticking "All slot" ticks every time slot; unticking clears them
  document.querySelectorAll(".ev-slot").forEach(c => c.checked = allBox.checked);
}
function onEvSlotChange(){
  // "All slot" is checked only when every individual slot is checked
  const allBox = document.querySelector(".ev-slot-all");
  if (!allBox) return;
  const slots = [...document.querySelectorAll(".ev-slot")];
  allBox.checked = slots.length > 0 && slots.every(c => c.checked);
}
function startEditVenue(id){
  const v = venueById(id);
  if (!v) return;
  $("evName").value = v.name;
  $("evCapacity").value = v.capacity;
  $("evFacilities").value = v.facilities;
  document.querySelectorAll(".ev-act").forEach(c => c.checked = v.activities.includes(c.value));
  document.querySelectorAll(".ev-slot").forEach(c => c.checked = !!(v.availableSlots && v.availableSlots.includes(c.value)));
  onEvSlotChange();
  // rental fee settings
  $("evRentRequired").checked = !!v.rentRequired;
  $("evRentFields").style.display = v.rentRequired ? "block" : "none";
  $("evRentFee").value = v.rentRequired ? (v.rentFee || 0) : "";
  $("evRentInfo").value = v.rentInfo || "";
  $("evEditId").value = id;
  $("evCancelBtn").style.display = "inline-block";
  window.scrollTo({ top: 0, behavior: "smooth" });
}
function resetEditVenueForm(){
  $("evName").value = ""; $("evCapacity").value = ""; $("evFacilities").value = "";
  document.querySelectorAll(".ev-act").forEach(c => c.checked = false);
  document.querySelectorAll(".ev-slot").forEach(c => c.checked = false);
  const allBox = document.querySelector(".ev-slot-all");
  if (allBox) allBox.checked = false;
  $("evRentRequired").checked = false;
  $("evRentFields").style.display = "none";
  $("evRentFee").value = "";
  $("evRentInfo").value = "";
  $("evEditId").value = "";
  $("evCancelBtn").style.display = "none";
}
async function saveEditVenue(){
  const name = $("evName").value.trim();
  const cap = parseInt($("evCapacity").value, 10);
  const facilities = $("evFacilities").value.trim();
  const acts = [...document.querySelectorAll(".ev-act:checked")].map(c => c.value);
  const slots = [...document.querySelectorAll(".ev-slot:checked")].map(c => c.value);
  const rentRequired = $("evRentRequired").checked;
  const rentFee = rentRequired ? parseFloat($("evRentFee").value) : 0;
  const rentInfo = rentRequired ? $("evRentInfo").value.trim() : "";
  const editId = $("evEditId").value;
  if (!name) { toast("Please enter a venue name."); return; }
  if (!cap || cap < 1) { toast("Please enter a capacity."); return; }
  if (!acts.length) { toast("Pick at least one activity type."); return; }
  if (!slots.length) { toast("Pick at least one available time slot."); return; }
  if (rentRequired && (!rentFee || rentFee < 0.5)) { toast("Please enter a valid rental fee (at least RM 0.50)."); return; }
  try {
    if (editId) {
      await api("/api/venues/update", { id: editId, name, capacity: cap, facilities, activities: acts.join("|"), availableSlots: slots.join("|"), rentRequired: rentRequired ? "true" : "false", rentFee: rentRequired ? rentFee : "", rentInfo });
      await refreshState();
      notify(`🏫 Venue updated: ${name} (${cap} seats).`);
      toast("Venue updated.");
    } else {
      await api("/api/venues/add", { name, capacity: cap, facilities, activities: acts.join("|"), availableSlots: slots.join("|"), rentRequired: rentRequired ? "true" : "false", rentFee: rentRequired ? rentFee : "", rentInfo });
      await refreshState();
      notify(`🏫 New venue added: ${name} (${cap} seats).`);
      toast("New venue added.");
    }
    resetEditVenueForm(); renderEditVenue();
  } catch (e) { toast(e.message); }
}

/* ---------- install as app (PWA) ---------- */
let deferredInstallPrompt = null;
const installBtn = $("installBtn");
window.addEventListener("beforeinstallprompt", e => {
  e.preventDefault();
  deferredInstallPrompt = e;
  if (installBtn) installBtn.style.display = "inline-block";
});
if (installBtn) installBtn.addEventListener("click", async () => {
  if (!deferredInstallPrompt) return;
  deferredInstallPrompt.prompt();
  const { outcome } = await deferredInstallPrompt.userChoice;
  if (outcome === "accepted") { installBtn.style.display = "none"; toast("App installed! Find it in your apps list / home screen."); }
  deferredInstallPrompt = null;
});
window.addEventListener("appinstalled", () => {
  if (installBtn) installBtn.style.display = "none";
});
if ("serviceWorker" in navigator) {
  navigator.serviceWorker.register("sw.js").catch(err => console.warn("SW registration failed:", err));
}

/* ---------- init ---------- */
async function init(){
  // restore only the local session; ALL data comes from the Java backend.
  // defensive: a corrupted/partial stored session is treated as logged-out
  try {
    const stored = JSON.parse(localStorage.getItem("um_session") || "null");
    session = (stored && stored.email) ? stored : null;
    if (!session) localStorage.removeItem("um_session");
  } catch(e) { session = null; localStorage.removeItem("um_session"); }
  notifications = []; userNotifs = []; participations = []; leaveRequests = []; broadcasts = [];
  try {
    await refreshState();      // venues + bookings + broadcasts from data/campusevent.txt via Java
  } catch (e) {
    toast("Cannot reach the Java backend — is `java campusevent.Server` running?");
  }
  renderSession();
  renderProfileChip();
  checkReminders();
  renderDiscover();
  renderVenues();
  renderBell();
  // initialize the login/sign-up hint text
  toggleSignupMode(); toggleSignupMode();
  // chatbot history + greeting are loaded inside renderSession() per account
}
init();
// refresh from backend periodically so other users' actions appear live
setInterval(async () => { try { await refreshState(); renderBell(); } catch(e) {} }, 15000);