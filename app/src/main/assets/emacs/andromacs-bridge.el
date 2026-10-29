;;; andromacs-bridge.el --- NDJSON JSON-RPC bridge for andromacs  -*- lexical-binding: t; -*-

;; Copyright (C) 2026 andromacs contributors
;;
;; This file is part of andromacs' bundled Emacs engine (ADR-0012).
;;
;; andromacs is free software: you can redistribute it and/or modify it
;; under the terms of the GNU General Public License as published by the
;; Free Software Foundation, either version 3 of the License, or (at your
;; option) any later version.
;;
;; andromacs is distributed in the hope that it will be useful, but
;; WITHOUT ANY WARRANTY; without even the implied warranty of
;; MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU
;; General Public License for more details.
;;
;; You should have received a copy of the GNU General Public License along
;; with andromacs.  If not, see <https://www.gnu.org/licenses/>.

;;; Commentary:

;; Minimal sidecar for the andromacs app (protocol S-008: JSON-RPC 2.0 over
;; NDJSON on stdin/stdout).
;;
;; Started as:
;;
;;   emacs -Q --batch -l andromacs-bridge.el
;;
;; Nothing is read from the terminal: in batch mode Emacs reads a line from
;; standard input with `read-string', and answers with
;; `send-string-to-terminal' (which flushes), so every request gets exactly
;; one response line.  Diagnostics go to stderr only; stdout carries the
;; protocol and nothing else.
;;
;; Implemented methods (v1): `hello', `status', `cancel', `shutdown'.
;; Everything else answers JSON-RPC error -32601 ("method not supported"):
;; the app falls back to its native implementation for those features
;; (ADR-0005) instead of pretending the engine handled them.

;;; Code:

(require 'json)
(require 'subr-x)

(defconst andromacs-bridge-protocol-version "1"
  "Protocol version implemented by this bridge (S-008).")

(defconst andromacs-bridge-version "1"
  "Bridge implementation version, reported by `status'.")

(defun andromacs-bridge--write (object)
  "Serialize OBJECT and write it as one flushed NDJSON line to stdout.
Object keys are plain symbols (as produced by `json-parse-string' with
`:object-type' `alist'); `json-serialize' writes them without a colon."
  (send-string-to-terminal
   (concat (json-serialize object) "\n")))

(defun andromacs-bridge--error (id code message &optional data)
  "Send a JSON-RPC error response for request ID."
  (andromacs-bridge--write
   (list :jsonrpc "2.0"
         :id id
         :error (append (list :code code :message message)
                        (when data (list :data data))))))

(defun andromacs-bridge--result (id result)
  "Send a JSON-RPC success response for request ID with RESULT."
  (andromacs-bridge--write
   (list :jsonrpc "2.0" :id id :result result)))

(defun andromacs-bridge--engine-version ()
  "Human readable engine version reported in `hello'."
  (format "GNU Emacs %s / andromacs-bridge %s" emacs-version
          andromacs-bridge-version))

(defun andromacs-bridge--handle-hello (_params)
  "Handle the `hello' handshake (idempotent, no side effects)."
  (list :protocolVersion andromacs-bridge-protocol-version
        :engineVersion (andromacs-bridge--engine-version)))

(defun andromacs-bridge--handle-status (params)
  "Handle `status'; PARAMS may carry verbose but nothing here is expensive."
  (list :available t
        :busy :false
        :tasks (vector)
        :protocolVersion andromacs-bridge-protocol-version
        :engineVersion (andromacs-bridge--engine-version)
        :verbose (if (eq t (alist-get 'verbose params)) t :false)))

(defun andromacs-bridge--parse (line)
  "Parse LINE into an alist; return the symbol `parse-error' on failure."
  (condition-case err
      (json-parse-string line :object-type 'alist
                              :array-type 'array
                              :null-object :null
                              :false-object :false)
    (error
     (andromacs-bridge--error :null -32700 "parse error"
                              (format "%s" (error-message-string err)))
     'parse-error)))

(defun andromacs-bridge--handle-request (line)
  "Parse and answer one NDJSON request LINE.
Returns nil when the sidecar should stop (`shutdown'), non-nil otherwise."
  (let ((request (andromacs-bridge--parse line)))
    (cond
     ((eq request 'parse-error) t)
     ((not (listp request))
      (andromacs-bridge--error :null -32600 "invalid request")
      t)
     (t
      (let* ((id (alist-get 'id request))
             (method (alist-get 'method request))
             (params (alist-get 'params request)))
        (cond
         ((not (stringp method))
          (andromacs-bridge--error (or id :null) -32600 "invalid request")
          t)
         ((string= method "hello")
          (andromacs-bridge--result id (andromacs-bridge--handle-hello params))
          t)
         ((string= method "status")
          (andromacs-bridge--result id (andromacs-bridge--handle-status params))
          t)
         ((string= method "cancel")
          ;; Everything here is synchronous, so cancelling is a no-op.
          (andromacs-bridge--result id (list :ok t))
          t)
         ((string= method "shutdown")
          (andromacs-bridge--result id (list :ok t))
          nil)
         (t
          (andromacs-bridge--error (or id :null) -32601
                                   (format "method not supported: %s" method))
          t)))))))

(defun andromacs-bridge--read-line ()
  "Read one line from standard input; nil at end of input."
  (condition-case nil
      (read-string "")
    (end-of-file nil)
    (error nil)))

(defun andromacs-bridge--serve ()
  "Serve JSON-RPC requests until `shutdown' or end of input."
  (let ((running t))
    (while running
      (let ((line (andromacs-bridge--read-line)))
        (if (null line)
            (setq running nil)
          (setq line (string-trim line))
          (unless (string-empty-p line)
            (condition-case err
                (setq running (andromacs-bridge--handle-request line))
              (error
               ;; A bridge bug must not kill the sidecar: report and continue.
               (andromacs-bridge--error :null -32603 "internal error"
                                        (format "%s" (error-message-string err)))))))))))

(provide 'andromacs-bridge)

;;; andromacs-bridge.el ends here

(andromacs-bridge--serve)
