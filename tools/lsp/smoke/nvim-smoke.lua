-- Headless Neovim smoke test for the JMLtk language server.
--
-- Exercises the real client paths: initialization, hover (floating window), pushed diagnostics,
-- document symbols (picker) and code actions (picker). Run through scripts/lsp-client-smoke.sh.
local root = assert(vim.env.DEMO_PROJECT, "DEMO_PROJECT is not set")
local lsp = assert(vim.env.JMLTK_LSP, "JMLTK_LSP is not set")

local function fail(message)
  error("nvim lsp smoke: " .. message .. "\n", 0)
end

local function wait_for(predicate, timeout, what)
  if not vim.wait(timeout, predicate, 50) then
    fail("timeout while waiting for " .. what)
  end
end

local function close_floats()
  for _, win in ipairs(vim.api.nvim_list_wins()) do
    if vim.api.nvim_win_get_config(win).relative ~= "" then
      vim.api.nvim_win_close(win, true)
    end
  end
end

local function edit(name)
  vim.cmd("edit " .. vim.fn.fnameescape(root .. "/" .. name))
end

edit("Demo.java")
local client_id = vim.lsp.start({
  name = "jmltk",
  cmd = { lsp, "--stdio" },
  root_dir = root,
})
if not client_id then
  fail("vim.lsp.start returned no client")
end
local client = vim.lsp.get_client_by_id(client_id)
wait_for(function()
  return client ~= nil and client.initialized
end, 30000, "initialize")

-- Hover through the client's floating-window path.
vim.api.nvim_win_set_cursor(0, { 6, 9 }) -- `requires` in the constructor contract
vim.lsp.buf.hover()
local hover_win
wait_for(function()
  for _, win in ipairs(vim.api.nvim_list_wins()) do
    if vim.api.nvim_win_get_config(win).relative ~= "" then
      hover_win = win
      return true
    end
  end
  return false
end, 15000, "hover window")
local hover_text =
  table.concat(vim.api.nvim_buf_get_lines(vim.api.nvim_win_get_buf(hover_win), 0, -1, false), "\n")
if not hover_text:find("requires", 1, true) then
  fail("hover window does not mention `requires`: " .. hover_text)
end
close_floats()

-- Push diagnostics: the server publishes a parse error for a broken buffer.
edit("Broken.java")
vim.lsp.buf_attach_client(0, client_id)
wait_for(function()
  return #vim.diagnostic.get(0) > 0
end, 20000, "pushed parse diagnostics")
local parse_diag = vim.diagnostic.get(0)[1]
if not parse_diag or not tostring(parse_diag.message):find("Parse", 1, true) then
  fail("unexpected diagnostic: " .. vim.inspect(parse_diag))
end

-- Document symbols through the client's location list.
edit("Demo.java")
vim.api.nvim_win_set_cursor(0, { 1, 0 })
local demo_win = vim.api.nvim_get_current_win()
vim.lsp.buf.document_symbol()
wait_for(function()
  return #vim.fn.getloclist(demo_win) > 0
end, 20000, "document symbols")
local symbol_text = {}
for _, item in ipairs(vim.fn.getloclist(demo_win)) do
  symbol_text[#symbol_text + 1] = item.text or ""
end
local symbols = table.concat(symbol_text, "\n")
if not symbols:find("push", 1, true) or not symbols:find("Clause requires", 1, true) then
  fail("document symbols do not contain the expected members:\n" .. symbols)
end
pcall(vim.cmd, "lclose")
vim.api.nvim_set_current_win(demo_win)

-- Code actions through the client's picker.
vim.api.nvim_win_set_cursor(0, { 46, 8 }) -- the `broken` contract
local action_items
vim.ui.select = function(items, _, on_choice)
  action_items = items
  on_choice(nil, nil)
end
vim.lsp.buf.code_action()
wait_for(function()
  return action_items ~= nil
end, 20000, "code actions")
if #(action_items or {}) == 0 then
  fail("no code actions offered for the contract")
end

print("nvim lsp smoke: ok")
vim.cmd("qa!")
