"use strict";

const $ = (id) => document.getElementById(id);
const conversation = $("conversation");
const input = $("message-input");
const sidebar = $("sidebar");
const shade = $("sidebar-shade");
let account = null;
let busy = false;
let nextBefore = null;

async function api(path, options = {}) {
  const response = await fetch(path, {
    credentials: "same-origin",
    headers: { Accept: "application/json", ...(options.body ? { "Content-Type": "application/json; charset=utf-8" } : {}) },
    ...options,
  });
  const raw = await response.text();
  let data = null;
  if (raw) {
    try { data = JSON.parse(raw); } catch { /* An HTTP error can have a non-JSON body. */ }
  }
  if (!response.ok) {
    const error = new Error(data?.message || `服务暂时不可用（HTTP ${response.status}）`);
    error.requestId = data?.requestId || "";
    throw error;
  }
  return data;
}

function closeSidebar() {
  sidebar.classList.remove("open");
  shade.hidden = true;
  $("sidebar-toggle").setAttribute("aria-expanded", "false");
}

function scrollBottom() {
  requestAnimationFrame(() => {
    $("chat-scroll").scrollTop = $("chat-scroll").scrollHeight;
  });
}

function addText(parent, tag, value, className) {
  const node = document.createElement(tag);
  node.textContent = value;
  if (className) node.className = className;
  parent.append(node);
  return node;
}

function addSources(body, reply) {
  const policies = Array.isArray(reply.citations) ? reply.citations : [];
  const transactions = Array.isArray(reply.transactionCitations) ? reply.transactionCitations : [];
  if (!policies.length && !transactions.length) return;
  const wrapper = addText(body, "div", "", "sources");
  if (policies.length) {
    const details = document.createElement("details");
    addText(details, "summary", `政策来源（${policies.length}）`);
    const list = document.createElement("ul");
    for (const source of policies) {
      const row = document.createElement("li");
      addText(row, "strong", source.documentTitle || source.documentId || "政策文档");
      addText(row, "span", ` · ${source.documentId || ""} v${source.version || "—"}`);
      addText(row, "code", source.paragraphId || "—");
      list.append(row);
    }
    details.append(list);
    wrapper.append(details);
  }
  if (transactions.length) {
    const details = document.createElement("details");
    addText(details, "summary", `交易来源（${transactions.length}）`);
    const list = document.createElement("ul");
    for (const source of transactions) {
      const row = document.createElement("li");
      addText(row, "strong", source.transactionId || "交易记录");
      addText(row, "span", " · 当前账号已核验");
      addText(row, "code", source.sku || "—");
      list.append(row);
    }
    details.append(list);
    wrapper.append(details);
  }
}

function addMessage(message, prepend = false) {
  $("welcome").hidden = true;
  const isUser = message.role === "user";
  const row = document.createElement("article");
  row.className = `message ${isUser ? "user" : "assistant"}`;
  if (!isUser) addText(row, "span", "✳", "assistant-avatar").setAttribute("aria-hidden", "true");
  const body = addText(row, "div", "", "message-body");
  if (!isUser && message.status) {
    const heading = addText(body, "div", "", "message-status");
    const labels = { "已回答": "已回答", "需澄清": "需要补充", "范围外": "服务范围", "转人工": "转人工", "处理失败": "暂时不可用" };
    const classes = { "已回答": "answered", "需澄清": "clarify", "范围外": "clarify", "转人工": "handoff", "处理失败": "failed" };
    addText(heading, "span", labels[message.status] || message.status,
      `status-tag ${classes[message.status] || "failed"}`);
    if (message.category) addText(heading, "span", message.category, "category-tag");
  }
  addText(body, "div", message.text || "", "message-text");
  if (!isUser) {
    addSources(body, message);
  }
  if (prepend) {
    conversation.insertBefore(row, conversation.querySelector(".message"));
  } else {
    conversation.append(row);
    scrollBottom();
  }
  return row;
}

function showTyping() {
  const row = document.createElement("article");
  row.className = "message assistant";
  addText(row, "span", "✳", "assistant-avatar").setAttribute("aria-hidden", "true");
  const body = addText(row, "div", "", "message-body");
  const dots = addText(body, "div", "", "typing");
  for (let i = 0; i < 3; i++) dots.append(document.createElement("i"));
  conversation.append(row);
  scrollBottom();
  return row;
}

function clearMessages() {
  for (const row of conversation.querySelectorAll(".message")) row.remove();
  $("welcome").hidden = false;
}

async function loadHistory() {
  try {
    const history = await api("/api/chat/history");
    clearMessages();
    for (const message of history?.messages || []) addMessage(message);
    nextBefore = history?.nextBefore ?? null;
    $("load-older").hidden = nextBefore === null;
  } catch {
    clearMessages();
    nextBefore = null;
    $("load-older").hidden = true;
  }
}

$("load-older").addEventListener("click", async () => {
  if (nextBefore === null) return;
  const button = $("load-older");
  button.disabled = true;
  try {
    const scroller = $("chat-scroll");
    const previousHeight = scroller.scrollHeight;
    const page = await api(`/api/chat/history?before=${nextBefore}`);
    for (const message of [...(page?.messages || [])].reverse()) addMessage(message, true);
    nextBefore = page?.nextBefore ?? null;
    button.hidden = nextBefore === null;
    scroller.scrollTop += scroller.scrollHeight - previousHeight;
  } catch (error) {
    button.textContent = `加载失败，点击重试`;
  } finally {
    button.disabled = false;
  }
});

function resizeInput() {
  input.style.height = "auto";
  input.style.height = `${Math.min(input.scrollHeight, 170)}px`;
}

function setBusy(value) {
  busy = value;
  $("send-button").disabled = value;
  input.readOnly = value;
  $("send-button").setAttribute("aria-label", value ? "正在回复" : "发送消息");
}

function setGuest() {
  account = null;
  $("account-state").textContent = "访客";
  $("login-form").hidden = false;
  $("account-info").hidden = true;
  $("orders-count").textContent = "—";
  $("orders-empty").textContent = "登录后显示当前账号有权查看的订单。";
  $("orders-empty").hidden = false;
  $("orders-list").replaceChildren();
  $("orders-list").hidden = true;
}

function setAccount(next) {
  account = next;
  $("account-state").textContent = next.accountType === "ADMIN" ? "管理员" : "买家";
  $("account-avatar").textContent = next.accountType === "ADMIN" ? "管" : "客";
  $("account-name").textContent = next.displayName || next.accountId;
  $("account-detail").textContent = next.accountId;
  $("login-form").hidden = true;
  $("account-info").hidden = false;
  $("auth-message").textContent = "";
}

function orderStatus(status) {
  return { PENDING: "待支付", PAID: "已支付", REFUNDED: "已退款" }[status] || status || "—";
}

function mentionOrder(id) {
  input.value = input.value.trim()
    ? `${input.value.trim()}\n订单号：${id}`
    : `关于订单 ${id}，`;
  resizeInput();
  closeSidebar();
  input.focus();
}

async function loadOrders() {
  $("orders-empty").hidden = false;
  $("orders-empty").textContent = "正在读取订单…";
  $("orders-list").hidden = true;
  try {
    const page = await api("/api/orders?limit=100&offset=0");
    const items = Array.isArray(page?.items) ? page.items : [];
    const list = $("orders-list");
    list.replaceChildren();
    $("orders-count").textContent = `${page?.total ?? items.length} 笔`;
    for (const order of items) {
      const button = document.createElement("button");
      button.type = "button";
      button.className = "order-item";
      button.title = `在对话中提及 ${order.transactionId}`;
      const top = addText(button, "div", "", "order-line");
      addText(top, "strong", order.transactionId);
      addText(top, "span", orderStatus(order.status));
      addText(button, "div", order.productName || order.sku || "商品", "order-name");
      addText(button, "span", (order.purchasedAt || "").slice(0, 10), "order-date");
      button.addEventListener("click", () => mentionOrder(order.transactionId));
      list.append(button);
    }
    $("orders-empty").hidden = items.length > 0;
    if (!items.length) $("orders-empty").textContent = "当前账号暂无订单，仍可咨询一般政策。";
    list.hidden = items.length === 0;
  } catch (error) {
    $("orders-count").textContent = "—";
    $("orders-empty").hidden = false;
    $("orders-empty").textContent = `订单读取失败：${error.message}`;
  }
}

$("chat-form").addEventListener("submit", async (event) => {
  event.preventDefault();
  if (busy) return;
  const message = input.value.trim();
  if (!message) return;
  input.value = "";
  resizeInput();
  addMessage({ role: "user", text: message });
  const placeholder = showTyping();
  setBusy(true);
  try {
    const response = await api("/api/chat/send", { method: "POST", body: JSON.stringify({ message }) });
    placeholder.remove();
    addMessage(response.reply);
  } catch (error) {
    placeholder.remove();
    addMessage({ role: "assistant", status: "处理失败", text: error.message, requestId: error.requestId });
  } finally {
    setBusy(false);
    input.focus();
  }
});

input.addEventListener("input", resizeInput);
input.addEventListener("keydown", (event) => {
  if (event.key === "Enter" && !event.shiftKey && !event.isComposing && !busy) {
    event.preventDefault();
    $("chat-form").requestSubmit();
  }
});

$("login-form").addEventListener("submit", async (event) => {
  event.preventDefault();
  const button = $("login-button");
  button.disabled = true;
  $("auth-message").textContent = "";
  try {
    const next = await api("/api/auth/login", {
      method: "POST",
      body: JSON.stringify({ accountId: $("account-id").value.trim(), password: $("password").value }),
    });
    $("password").value = "";
    setAccount(next);
    await Promise.all([loadOrders(), loadHistory()]);
    closeSidebar();
  } catch (error) {
    $("auth-message").textContent = error.message;
  } finally {
    button.disabled = false;
  }
});

$("logout-button").addEventListener("click", async () => {
  try {
    await api("/api/auth/logout", { method: "POST" });
    setGuest();
    await loadHistory();
    closeSidebar();
  } catch (error) {
    $("auth-message").textContent = error.message;
  }
});

$("sidebar-toggle").addEventListener("click", () => {
  const open = !sidebar.classList.contains("open");
  sidebar.classList.toggle("open", open);
  shade.hidden = !open;
  $("sidebar-toggle").setAttribute("aria-expanded", String(open));
});
shade.addEventListener("click", closeSidebar);

async function init() {
  try {
    setAccount(await api("/api/auth/me"));
    await loadOrders();
  } catch {
    setGuest();
  }
  await loadHistory();
  resizeInput();
}

init();
