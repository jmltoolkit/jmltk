;; Capture JMLtk LSP features in Emacs + eglot under a virtual X display.
;;
;; Environment: JMLTK_LSP (server executable), DEMO (Java file), SHOT_DIR, IMPORT
;; (ImageMagick `import`), DISPLAY.
(require 'eglot)
(require 'flymake)
(require 'jsonrpc)
(require 'cl-lib)

(setq eglot-sync-connect nil
      eglot-connect-timeout 90
      eglot-autoshutdown t
      inhibit-startup-screen t
      initial-scratch-message nil
      ring-bell-function 'ignore
      fido-vertical-mode t
      icomplete-show-matches-on-no-input t)

(add-to-list 'eglot-server-programs
             `(java-mode . (,(getenv "JMLTK_LSP") "--stdio")))
(load-theme 'tango-dark t)
(menu-bar-mode -1)
(when (fboundp 'tool-bar-mode) (tool-bar-mode -1))
(when (fboundp 'scroll-bar-mode) (scroll-bar-mode -1))
(global-display-line-numbers-mode 1)
(column-number-mode 1)
(setq-default mode-line-format
              '("%e" mode-line-buffer-identification "   " mode-line-position))

(defvar capture-shot-dir (getenv "SHOT_DIR"))
(defvar capture-demo (getenv "DEMO"))
(defvar capture-import (getenv "IMPORT"))

(defun capture-log (msg)
  (with-temp-buffer
    (insert (format-time-string "%H:%M:%S ") msg "\n")
    (append-to-file (point-min) (point-max) (expand-file-name "capture.log" capture-shot-dir))))

(defun capture-shot (name)
  (let ((file (expand-file-name name capture-shot-dir)))
    (call-process capture-import nil nil nil "-display" (or (getenv "DISPLAY") ":99")
                  "-window" "root" file)
    (capture-log (format "captured %s" name))))

(defun capture-later (secs fn)
  (run-at-time secs nil fn))

(defun capture-server ()
  (with-current-buffer (get-file-buffer capture-demo)
    (eglot-current-server)))

(defun capture-wait-eglot (fn tries)
  (if (capture-server)
      (progn (capture-log "eglot connected") (funcall fn))
    (if (<= tries 0)
        (progn (capture-log "eglot did not connect") (kill-emacs 1))
      (run-at-time 1 nil #'capture-wait-eglot fn (1- tries)))))

(defun capture-goto (needle &optional offset)
  (switch-to-buffer (get-file-buffer capture-demo))
  (goto-char (point-min))
  (if (search-forward needle nil t)
      (goto-char (+ (match-beginning 0) (or offset 0)))
    (capture-log (format "not found: %s" needle))))

(defun capture-make (title text)
  (let ((buffer (get-buffer-create (format "*%s*" title))))
    (with-current-buffer buffer
      (erase-buffer)
      (insert text)
      (goto-char (point-min))
      (special-mode)
      (setq header-line-format (propertize (format " %s " title) 'face 'bold)))
    buffer))

(defun capture-show-below (source feature height)
  (delete-other-windows)
  (switch-to-buffer source)
  (split-window-below (- height))
  (other-window 1)
  (switch-to-buffer feature)
  (goto-char (point-min))
  (other-window -1))

(defun capture-show-right (source feature width)
  (delete-other-windows)
  (switch-to-buffer source)
  (split-window-right (- width))
  (other-window 1)
  (switch-to-buffer feature)
  (goto-char (point-min))
  (other-window -1))

(defun capture-request (server method params)
  (jsonrpc-request server method params :timeout 60))

(defun capture-start ()
  (with-current-buffer (find-file-noselect capture-demo)
    (java-mode)
    (capture-log "opening demo, starting eglot")
    (call-interactively #'eglot))
  (capture-wait-eglot #'capture-editor 90))

(defun capture-editor ()
  (switch-to-buffer (get-file-buffer capture-demo))
  (goto-char (point-min))
  (recenter 0)
  (capture-later 2 (lambda () (capture-shot "01-editor.png") (capture-hover))))

(defun capture-hover ()
  (capture-goto "requires" 1)
  (let* ((server (capture-server))
         (params (list :textDocument (eglot--TextDocumentIdentifier)
                       :position (eglot--pos-to-lsp-position)))
         (result (capture-request server :textDocument/hover params))
         (contents (plist-get result :contents))
         (text (or (plist-get contents :value) (format "%s" contents)))
         (feature (capture-make "JML hover"
                                (format "textDocument/hover at Demo.java:%d\n\n%s\n"
                                        (line-number-at-pos) text))))
    (capture-goto "requires" 1)
    (recenter 0)
    (capture-show-below (get-file-buffer capture-demo) feature 22))
  (capture-later 2 (lambda () (capture-shot "02-hover.png") (capture-diagnostics))))

(defun capture-buffer-server (buffer)
  (with-current-buffer buffer (eglot-current-server)))

(defun capture-wait-buffer-eglot (buffer fn tries)
  (if (capture-buffer-server buffer)
      (funcall fn)
    (if (<= tries 0)
        (progn (capture-log "diagnostics buffer not managed") (capture-actions))
      (run-at-time 1 nil #'capture-wait-buffer-eglot buffer fn (1- tries)))))

(defun capture-diagnostics ()
  (let ((errors (expand-file-name "Diagnostics.java" (file-name-directory capture-demo))))
    (let ((buffer (find-file-noselect errors)))
      (with-current-buffer buffer (java-mode))
      (capture-wait-buffer-eglot buffer #'capture-render-diagnostics 30))))

(defun capture-render-diagnostics ()
  (let ((source (get-file-buffer (expand-file-name "Diagnostics.java" (file-name-directory capture-demo)))))
    (with-current-buffer source
      (let* ((server (eglot-current-server))
             (params (list :textDocument (eglot--TextDocumentIdentifier)))
             (report (capture-request server :textDocument/diagnostic params))
             (items (plist-get report :items))
             (lines (mapconcat
                     (lambda (item)
                       (format "line %-3d  %s"
                               (1+ (plist-get (plist-get (plist-get item :range) :start) :line))
                               (plist-get item :message)))
                     (append items nil) "\n"))
             (feature (capture-make "JML diagnostics (Diagnostics.java)"
                                    (format "textDocument/diagnostic (%d finding(s))\n\n%s\n"
                                            (length items) lines))))
        (goto-char (point-min))
        (forward-line 1)
        (capture-show-below source feature 15))))
  (capture-later 2 (lambda () (capture-shot "03-diagnostics.png") (capture-actions))))

(defun capture-actions ()
  (capture-goto "public void broken" 0)
  (forward-line -1)
  (beginning-of-line)
  (search-forward "ensures" nil t)
  (let* ((server (capture-server))
         (pos (eglot--pos-to-lsp-position))
         (params (list :textDocument (eglot--TextDocumentIdentifier)
                       :range (list :start pos :end pos)
                       :context (list :diagnostics [])))
         (actions (capture-request server :textDocument/codeAction params))
         (lines (mapconcat
                 (lambda (action)
                   (format "- %s" (or (plist-get action :title)
                                      (plist-get (plist-get action :command) :title))))
                 (append actions nil) "\n"))
         (feature (capture-make "JML code actions"
                                (format "textDocument/codeAction (%d action(s))\n\n%s\n"
                                        (length actions) lines))))
    (capture-goto "public void broken" 0)
    (forward-line -1)
    (beginning-of-line)
    (recenter -10)
    (capture-show-below (get-file-buffer capture-demo) feature 9))
  (capture-later 2 (lambda () (capture-shot "04-code-actions.png") (capture-symbols))))

(defun capture-symbols ()
  (with-current-buffer (get-file-buffer capture-demo)
    (condition-case err
        (let* ((server (eglot-current-server))
               (params (list :textDocument (eglot--TextDocumentIdentifier)))
               (symbols (jsonrpc-request server :textDocument/documentSymbol params :timeout 30))
               (feature (with-temp-buffer
                          (insert "textDocument/documentSymbol\n\n")
                          (cl-labels ((render (nodes depth)
                                              (dolist (node (append nodes nil))
                                                (insert (make-string (* depth 2) ?\s)
                                                        "- " (plist-get node :name)
                                                        "  [" (number-to-string (plist-get node :kind)) "]\n")
                                                (render (plist-get node :children) (1+ depth)))))
                            (render (append symbols nil) 0))
                          (capture-make "JML document symbols" (buffer-string)))))
          (capture-goto "public class Demo" 0)
          (recenter 0)
          (capture-show-right (get-file-buffer capture-demo) feature 62))
      (error (capture-log (format "symbols: %S" err)))))
  (capture-later 2 (lambda () (capture-shot "05-symbols.png") (capture-log "done") (kill-emacs 0))))

(add-hook 'emacs-startup-hook #'capture-start)
