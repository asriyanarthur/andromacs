;;; andromacs-bridge-self-test.el --- self-check for the andromacs bridge  -*- lexical-binding: t; -*-

;; Copyright (C) 2026 andromacs contributors
;;
;; This file is part of andromacs' bundled Emacs engine (ADR-0012).
;;
;; andromacs is free software: you can redistribute it and/or modify it
;; under the terms of the GNU General Public License as published by the
;; Free Software Foundation, either version 3 of the License, or (at your
;; option) any later version.

;;; Commentary:

;; Plain-assert self-check for `andromacs-bridge.el'.  It is NOT shipped in the
;; APK: it lives in the repository and is pushed to a device next to the bridge.
;;
;; Run it against the real bundled binary (from the repository root, with a
;; connected device/emulator):
;;
;;   ./scripts/emacs-bridge-selftest.sh
;;
;; Requirements:
;;   ANDROMACS_SELF_TEST_MIRROR   mirror base (parent of the dir with state.tsv)
;;   ANDROMACS_SELF_TEST_FIXTURES fixtures copied into the mirror by the runner
;;
;; Output is `ok N - description' / `not ok N - description', ERT-like, and the
;; exit code is 1 when anything failed.  Handler output is captured instead of
;; written, so the test also runs on a development machine with Emacs + org:

;;   emacs -Q --batch --eval '(setq andromacs-bridge-autostart nil)' \
;;         -l app/src/main/assets/emacs/andromacs-bridge.el \
;;         -l emacs/tests/andromacs-bridge-self-test.el

;;; Code:

(require 'cl-lib)
(require 'json)

(defvar andromacs-bridge-self-test--checks 0)
(defvar andromacs-bridge-self-test--failures 0)

(defun ast--say (text)
  "Write TEXT to stdout immediately (batch mode buffers `princ')."
  (send-string-to-terminal text))

(defun ast--report (description ok detail)
  "Report one check."
  (setq andromacs-bridge-self-test--checks (1+ andromacs-bridge-self-test--checks))
  (cond
   (ok (ast--say (format "ok %d - %s\n" andromacs-bridge-self-test--checks description)))
   (t
    (setq andromacs-bridge-self-test--failures
          (1+ andromacs-bridge-self-test--failures))
    (ast--say (format "not ok %d - %s%s\n"
                   andromacs-bridge-self-test--checks description
                   (if detail (format "\n  # %s" detail) ""))))))

(defun ast--check (description value)
  "Check that VALUE is non-nil."
  (ast--report description (and value t) (format "value: %S" value)))

(defun ast--equal (description expected actual)
  "Check that ACTUAL equals EXPECTED."
  (ast--report description (equal expected actual)
               (format "expected: %S\n  # actual:   %S" expected actual)))

(defun ast--request (json)
  "Send JSON to the bridge and return the captured response alist."
  (let ((captured nil))
    (cl-letf (((symbol-function 'andromacs-bridge--write)
               (lambda (object) (setq captured object))))
      (andromacs-bridge--handle-request json))
    captured))

(defun ast--result (json)
  "Result object of the response to JSON, or nil on error."
  (plist-get (ast--request json) :result))

(defun ast--error-code (json)
  "JSON-RPC error code of the response to JSON, or nil."
  (plist-get (plist-get (ast--request json) :error) :code))

(defun ast--entries (json)
  "Entries of an agenda/build response."
  (append (plist-get (ast--result json) :entries) nil))

(defun ast--outline-items (path query)
  "Items of an outline/query response for PATH/QUERY as a list.
The request is built with `json-serialize' so match strings with quotes
need no manual JSON escaping."
  (append
   (plist-get
    (ast--result
     (json-serialize
      (list :jsonrpc "2.0" :id 16 :method "outline/query"
            :params (list :path path :query query))))
    :items)
   nil))

(defun ast--outline-lines (path query)
  "startLine values (0-based, wire format) of an outline/query response."
  (mapcar (lambda (item) (plist-get item :startLine))
          (ast--outline-items path query)))

(defun ast--find (entries path line)
  "Entry of ENTRIES for PATH at LINE, or nil."
  (seq-find (lambda (entry)
              (and (equal (plist-get entry :path) path)
                   (equal (plist-get entry :startLine) line)))
            entries))

(defun ast--subset (entry keys)
  "Alist of ENTRY restricted to KEYS (keywords), nil values dropped."
  (delq nil
        (mapcar (lambda (key)
                  (let ((value (plist-get entry key)))
                    (and value (cons (intern (substring (symbol-name key) 1))
                                     value))))
                keys)))

(defun ast--mirror-root ()
  "Mirror root for this run (must contain state.tsv)."
  (let ((base (or (getenv "ANDROMACS_SELF_TEST_MIRROR")
                  (error "ANDROMACS_SELF_TEST_MIRROR is not set"))))
    (setq default-directory (file-name-as-directory (expand-file-name base)))
    (andromacs-bridge--mirror-root)))

(defun ast--run ()
  "Run all checks."
  (let ((root (ast--mirror-root)))
    (ast--check "mirror root is detected" root)
    (unless root (error "No mirror root in %s" default-directory))

    ;; --- handshake (S-010 regression) ------------------------------------
    (let* ((hello (ast--result "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"hello\",\"params\":{}}"))
           (status (ast--result "{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"status\",\"params\":{}}")))
      (ast--equal "hello protocol version" "1" (plist-get hello :protocolVersion))
      (ast--check "hello engine version mentions Emacs"
                  (string-match-p "GNU Emacs" (plist-get hello :engineVersion)))
      (ast--equal "status is available" t (plist-get status :available))
      (ast--equal "status is not busy" :false (plist-get status :busy)))

    ;; --- agenda/build ----------------------------------------------------
    ;; Goldens need every entry, so the byte budget AND the entry limit are
    ;; lifted here; both knobs are checked separately below. (The limit became
    ;; necessary when T-150 added large-400k.org: with the default 2000 the
    ;; alphabetical scan truncates inside large.org, before planning.org.)
    (let ((andromacs-bridge-max-response-bytes 10000000)
          (andromacs-bridge-entry-limit 100000))
      (let* ((json "{\"jsonrpc\":\"2.0\",\"id\":3,\"method\":\"agenda/build\",\"params\":{\"query\":\"\"}}")
             (agenda (ast--result json))
             (entries (ast--entries json))
             (tax (ast--find entries "planning.org" 2))
             (presentation (ast--find entries "planning.org" 11))
             (plants (ast--find entries "planning.org" 15))
             (done (ast--find entries "planning.org" 7)))
        (ast--check "agenda returns entries" (> (length entries) 0))
        (ast--equal "deadline wins over scheduled (planning.org:3)"
                    '((path . "planning.org") (startLine . 2)
                      (title . "Submit tax declaration") (date . "2026-04-30")
                      (todo . "TODO"))
                    (and tax (ast--subset tax '(:path :startLine :title :date :todo))))
        (ast--equal "deadline-only entry (planning.org:12)"
                    "2026-03-20" (plist-get presentation :date))
        (ast--equal "custom TODO keyword NEXT is active"
                    "NEXT" (plist-get plants :todo))
        (ast--equal "repeater is reduced to an ISO date"
                    "2026-03-02" (plist-get plants :date))
        (ast--check "DONE headlines are excluded" (null done))
        (ast--check "no entries from .conflict-backups"
                    (null (seq-find (lambda (entry)
                                      (string-prefix-p "." (plist-get entry :path)))
                                    entries)))
        (ast--check "truncated is false when everything fits"
                    (eq :false (plist-get agenda :truncated)))

        ;; UTF-8 path/title round-trip.
        (let* ((unicode (seq-find (lambda (entry)
                                    (equal (plist-get entry :path) "unicode.org"))
                                  entries))
               (roundtrip (json-parse-string (json-serialize unicode)
                                             :object-type 'alist)))
          (ast--equal "cyrillic title" "Написать отчёт" (plist-get unicode :title))
          (ast--equal "cyrillic title survives JSON serialization"
                      "Написать отчёт" (alist-get 'title roundtrip)))))

    ;; --- protocol byte budget (OQ-016) -----------------------------------
    (let* ((json "{\"jsonrpc\":\"2.0\",\"id\":3,\"method\":\"agenda/build\",\"params\":{\"query\":\"\"}}")
           (agenda (ast--result json)))
      (ast--equal "default budget truncates a large agenda" t
                  (plist-get agenda :truncated))
      (ast--check "truncated response fits the protocol budget"
                  (<= (string-bytes (json-serialize agenda))
                      andromacs-bridge-max-response-bytes))
      (ast--check "truncated response still has entries"
                  (> (length (plist-get agenda :entries)) 0)))

    ;; --- org query -------------------------------------------------------
    (let ((waiting (ast--entries
                    "{\"jsonrpc\":\"2.0\",\"id\":4,\"method\":\"agenda/build\",\"params\":{\"query\":\"TODO=\\\"WAITING\\\"\"}}")))
      (ast--equal "query TODO=WAITING matches one entry" 1 (length waiting))
      (ast--equal "query result keeps its path" "todo.org"
                  (plist-get (car waiting) :path)))
    (let ((tagged (ast--entries
                   "{\"jsonrpc\":\"2.0\",\"id\":5,\"method\":\"agenda/build\",\"params\":{\"query\":\"+work\"}}")))
      (ast--check "tag query +work matches entries" (> (length tagged) 0))
      (ast--check "tag query only returns tagged files"
                  (seq-every-p (lambda (entry)
                                 (member (plist-get entry :path)
                                         '("todo.org" "large.org")))
                               tagged)))

    ;; --- file/index + file/changed --------------------------------------
    (let ((indexed (ast--result
                    "{\"jsonrpc\":\"2.0\",\"id\":6,\"method\":\"file/index\",\"params\":{\"path\":\"planning.org\",\"hash\":\"sha256:abc\",\"revision\":3}}"))
          (changed (ast--result
                    "{\"jsonrpc\":\"2.0\",\"id\":7,\"method\":\"file/changed\",\"params\":{\"path\":\"planning.org\",\"revision\":4}}"))
          (status (ast--result
                   "{\"jsonrpc\":\"2.0\",\"id\":8,\"method\":\"status\",\"params\":{}}")))
      (ast--equal "file/index counts headlines" 5 (plist-get indexed :indexed))
      (ast--check "file/index reports elapsed time" (>= (plist-get indexed :elapsedMs) 0))
      (ast--equal "file/changed acknowledges" t (plist-get changed :ok))
      (ast--check "status reports indexed files"
                  (>= (plist-get status :indexedFiles) 1)))

    ;; --- outline/query ---------------------------------------------------
    (let* ((items (plist-get
                   (ast--result
                    "{\"jsonrpc\":\"2.0\",\"id\":9,\"method\":\"outline/query\",\"params\":{\"path\":\"unicode.org\",\"query\":\"\"}}")
                   :items))
           (levels (plist-get
                    (ast--result
                     "{\"jsonrpc\":\"2.0\",\"id\":10,\"method\":\"outline/query\",\"params\":{\"path\":\"unicode.org\",\"query\":\"LEVEL=2\"}}")
                    :items)))
      (ast--equal "outline/query returns every headline" 5 (length items))
      (ast--equal "outline/query keeps the first headline"
                  "Привет, мир" (plist-get (aref items 0) :title))
      (ast--equal "outline/query honours LEVEL" 2 (length levels)))

    ;; --- outline/query match expressions (T-092, S-016 FR-2) -------------
    ;; The bridge passes org MATCH verbatim to `org-map-entries'; these cases
    ;; pin the TODO-keyword, tag, property and planning semantics on the
    ;; shared fixtures (startLine is 0-based, like the wire format).
    (let ((waiting (ast--outline-items "todo.org" "TODO=\"WAITING\"")))
      (ast--equal "outline/query TODO keyword matches one headline"
                  '(14) (mapcar (lambda (item) (plist-get item :startLine))
                                waiting))
      (ast--equal "outline/query TODO keyword keeps the title"
                  "Review by colleague" (plist-get (car waiting) :title)))
    (ast--equal "outline/query tag match inherits to children"
                '(11 14 17) (ast--outline-lines "todo.org" "+work"))
    (ast--equal "outline/query property match (Effort)"
                '(2) (ast--outline-lines "properties.org" "Effort=\"2h\""))
    (ast--equal "outline/query property match (Location)"
                '(9) (ast--outline-lines "properties.org" "Location=\"Home\""))
    (ast--equal "outline/query DEADLINE filter"
                '(11) (ast--outline-lines
                       "planning.org" "DEADLINE<=\"<2026-03-31>\""))
    (ast--equal "outline/query SCHEDULED filter"
                '(15 19) (ast--outline-lines
                          "planning.org" "SCHEDULED>=\"<2026-03-02>\""))
    (ast--equal "outline/query planning + TODO combine"
                '(15) (ast--outline-lines
                       "planning.org"
                       "SCHEDULED>=\"<2026-03-02>\"+TODO=\"NEXT\""))

    ;; --- limits and errors ----------------------------------------------
    (let ((saved andromacs-bridge-entry-limit))
      (unwind-protect
          (progn
            (setq andromacs-bridge-entry-limit 3)
            (let ((tiny (ast--result
                         "{\"jsonrpc\":\"2.0\",\"id\":11,\"method\":\"agenda/build\",\"params\":{\"query\":\"\"}}")))
              (ast--equal "entry limit truncates" 3 (length (plist-get tiny :entries)))
              (ast--equal "entry limit sets truncated" t (plist-get tiny :truncated))))
        (setq andromacs-bridge-entry-limit saved)))
    (ast--equal "traversal path is rejected" -32001
                (ast--error-code
                 "{\"jsonrpc\":\"2.0\",\"id\":12,\"method\":\"file/index\",\"params\":{\"path\":\"../etc/passwd\",\"hash\":\"x\",\"revision\":1}}"))
    (ast--equal "absolute path is rejected" -32001
                (ast--error-code
                 "{\"jsonrpc\":\"2.0\",\"id\":13,\"method\":\"file/index\",\"params\":{\"path\":\"/etc/passwd\",\"hash\":\"x\",\"revision\":1}}"))
    (ast--equal "unknown method is -32601" -32601
                (ast--error-code
                 "{\"jsonrpc\":\"2.0\",\"id\":14,\"method\":\"export/run\",\"params\":{}}"))
    (ast--equal "broken JSON is -32700" -32700
                (ast--error-code "{\"jsonrpc\":\"2.0\",\"id\":"))
    (ast--equal "missing file is rejected without prompting" -32602
                (ast--error-code
                 "{\"jsonrpc\":\"2.0\",\"id\":15,\"method\":\"file/index\",\"params\":{\"path\":\"absent.org\",\"hash\":\"x\",\"revision\":1}}"))

    (ast--say (format "1..%d\n" andromacs-bridge-self-test--checks))
    (ast--say (format "# %d checks, %d failures\n"
                      andromacs-bridge-self-test--checks
                      andromacs-bridge-self-test--failures))
    (kill-emacs (if (zerop andromacs-bridge-self-test--failures) 0 1))))

(ast--run)

;;; andromacs-bridge-self-test.el ends here
