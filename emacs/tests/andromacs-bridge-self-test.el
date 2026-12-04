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

(defun ast--scan-agenda ()
  "Agenda entries built by a DIRECT scan (ground truth for index parity).
Empty-query composition of `andromacs-bridge--agenda': `--headlines' over
`--org-files', the active filter and the `--agenda-entry' wire format.
Limits are NOT applied: compare under lifted limits (T-245, S-042 FR-1.4)."
  (let ((entries nil))
    (dolist (path (andromacs-bridge--org-files))
      (dolist (headline (andromacs-bridge--headlines
                         (andromacs-bridge--file-name path) nil))
        (when (andromacs-bridge--active-p headline)
          (push (andromacs-bridge--agenda-entry path headline) entries))))
    (nreverse entries)))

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

(defun ast--capture-json (params)
  "Serialized capture/render request for PARAMS (a plist)."
  (json-serialize (list :jsonrpc "2.0" :id 40 :method "capture/render" :params params)))

(defun ast--capture (params)
  "Result object of a capture/render response, or nil on error."
  (ast--result (ast--capture-json params)))

(defun ast--capture-error (params)
  "JSON-RPC error code of a capture/render response, or nil."
  (ast--error-code (ast--capture-json params)))

(defun ast--org-capture-trial (file type template olp)
  "Run REAL org-capture on FILE and return (:insert :line :after).
TYPE is entry or plain; OLP is a list of headline titles, or nil for a
plain (file ...) EOF target.  The template carries :no-save t, so finalize
keeps the placement in memory only -- the fixture on disk must stay
byte-unchanged (asserted here).  :insert/:line are org's inserted region
\(:begin-marker..:end-marker), normalized to a whole-line insertion exactly
like the bridge does (a leading terminator newline on an unterminated last
line is dropped; the app's insertAtLine supplies it).  This is the ground
truth the bridge proposal is cross-checked against (T-094 round 3)."
  (let* ((before (ast--file-string file))
         (org-capture-templates
          (list (list "k" "selftest" type
                      (if olp `(file+olp ,file ,@olp) `(file ,file))
                      template :no-save t)))
         (org-inhibit-startup t)
         (org-startup-folded nil)
         (enable-local-variables nil)
         (create-lockfiles nil)
         (org-id-track-globally nil)
         (org-agenda-files nil)
         (inhibit-message t)
         base result)
    (org-capture nil "k")
    (let* ((plist org-capture-current-plist)
           (beg (plist-get plist :begin-marker))
           (end (plist-get plist :end-marker)))
      (setq base (plist-get plist :buffer))
      (setq result
            (with-current-buffer base
              (let ((text (buffer-substring-no-properties beg end)))
                (if (save-excursion (goto-char beg) (bolp))
                    (list :insert text :line (1- (line-number-at-pos beg)))
                  (list :insert (substring text 1)
                        :line (line-number-at-pos beg))))))
      (org-capture-finalize)
      (setq result (plist-put result :after
                              (with-current-buffer base (buffer-string))))
      (kill-buffer base))
    (unless (equal before (ast--file-string file))
      (error "org-capture trial wrote the fixture: %s" file))
    result))

(defun ast--cross-check (description file type template olp bridge-params)
  "Compare a capture/render proposal with real org-capture on FILE.
The proposal's insert text and line must equal org's inserted region."
  (let* ((org (ast--org-capture-trial file type template olp))
         (proposal (ast--capture bridge-params)))
    (ast--equal (concat description " (insert == real org-capture)")
                (plist-get org :insert) (plist-get proposal :insert))
    (ast--equal (concat description " (line == real org-capture)")
                (plist-get org :line) (plist-get proposal :line))))

(defun ast--refile-json (params)
  "Serialized refile/plan request for PARAMS (a plist)."
  (json-serialize (list :jsonrpc "2.0" :id 50 :method "refile/plan" :params params)))

(defun ast--refile (params)
  "Result object of a refile/plan response, or nil on error."
  (ast--result (ast--refile-json params)))

(defun ast--refile-error (params)
  "JSON-RPC error code of a refile/plan response, or nil."
  (ast--error-code (ast--refile-json params)))

(defun ast--refile-error-reason (params)
  "The error.data.reason string of a refile/plan response, or nil."
  (let* ((resp (ast--request (ast--refile-json params)))
         (data (plist-get (plist-get resp :error) :data)))
    (plist-get data :reason)))

(defun ast--refile-params (source-path source-line target-path target-line source-hash target-hash)
  "refile/plan params plist at revision 5 for both files (selftest baseline)."
  (list :sourcePath source-path :sourceLine source-line
        :targetPath target-path :targetLine target-line
        :sourceRevision 5 :sourceHash source-hash
        :targetRevision 5 :targetHash target-hash))

(defun ast--export-json (params)
  "Serialized export/run request for PARAMS (a plist)."
  (json-serialize (list :jsonrpc "2.0" :id 60 :method "export/run" :params params)))

(defun ast--export (params)
  "Result object of an export/run response, or nil on error."
  (ast--result (ast--export-json params)))

(defun ast--export-error (params)
  "JSON-RPC error code of an export/run response, or nil."
  (ast--error-code (ast--export-json params)))

(defun ast--export-params (path format output-path)
  "export/run params plist for PATH/FORMAT/OUTPUT-PATH."
  (list :path path :format format :outputPath output-path))

(defun ast--clock-json (params)
  "Serialized clock/table request for PARAMS (a plist)."
  (json-serialize (list :jsonrpc "2.0" :id 70 :method "clock/table" :params params)))

(defun ast--clock (params)
  "Result object of a clock/table response, or nil on error."
  (ast--result (ast--clock-json params)))

(defun ast--clock-error (params)
  "JSON-RPC error code of a clock/table response, or nil."
  (ast--error-code (ast--clock-json params)))

(defun ast--clock-params (scope block &optional step)
  "clock/table params plist for SCOPE/BLOCK and optional STEP."
  (append (list :scope scope :block block)
          (when step (list :step step))))

(defun ast--clocktable-direct (files block step)
  "DIRECT org-clocktable over FILES for BLOCK/STEP (the parity ground truth).
Runs the same org dynamic-block writer the bridge uses
\(`org-dblock-write:clocktable', the `org-clock-report' / `#+BEGIN:
clocktable' machinery) in a temp buffer with the standard defaults and
returns the block content.  Read-only: the files are only visited."
  (require 'org-clock)
  (require 'org-id)
  (with-temp-buffer
    (let ((org-inhibit-startup t)
          (org-startup-folded nil)
          (org-agenda-files nil)
          (org-id-track-globally nil)
          (org-element-cache-persistent nil)
          (create-lockfiles nil)
          (system-time-locale "C")
          (inhibit-message t))
      (org-mode)
      (insert "#+BEGIN: clocktable\n#+END:\n")
      (goto-char (point-min))
      (forward-line 1)
      (open-line 1)
      (org-dblock-write:clocktable
       (list :scope files :block (intern block) :step (intern step)))
      (goto-char (point-min))
      (forward-line 1)
      (let ((beg (point)))
        (re-search-forward "^#\\+END:")
        (buffer-substring-no-properties beg (match-beginning 0))))))

(defun ast--line-pos (file line)
  "1-based char position where 0-based LINE starts in FILE."
  (with-temp-buffer (insert-file-contents file)
                    (goto-char (point-min)) (forward-line line) (point)))

(defun ast--line-offset (text line)
  "Char offset where 0-based LINE starts in TEXT (after the LINE-th newline)."
  (if (= line 0) 0
    (let ((seen 0) (i 0) (n (length text)) (off (length text)))
      (while (< i n)
        (when (= (aref text i) ?\n)
          (setq seen (1+ seen))
          (when (= seen line) (setq off (1+ i)) (setq i n)))
        (setq i (1+ i)))
      off)))

(defun ast--refile-trial (source-file source-line target-file target-line)
  "Run REAL org-refile on the fixtures; return (:source-after :target-after).
org-refile modifies only the visiting buffers, never saves them, so the
fixtures on disk stay byte-unchanged (asserted here).  TARGET-LINE -1 means
the file root (pos nil).  This is the ground truth the bridge plan is
cross-checked against (T-095)."
  (let* ((before-src (ast--file-string source-file))
         (before-tgt (ast--file-string target-file))
         (org-inhibit-startup t)
         (org-startup-folded nil)
         (enable-local-variables nil)
         (create-lockfiles nil)
         (org-id-track-globally nil)
         (org-refile-use-cache nil)
         (org-log-refile nil)
         (org-reverse-note-order nil)
         (org-odd-levels-only nil)
         (org-refile-allow-creating-parent-nodes nil)
         (org-after-refile-insert-hook nil)
         (inhibit-message t)
         (target-pos (if (< target-line 0) nil (ast--line-pos target-file target-line)))
         (src (find-file-noselect source-file 'nowarn))
         result)
    (cl-letf (((symbol-function 'bookmark-set) (lambda (&rest _))))
      (with-current-buffer src
        (goto-char (point-min))
        (forward-line source-line)
        (org-refile nil nil (list "selftest" target-file nil target-pos)))
      (setq result
            (list :source-after (with-current-buffer src (buffer-string))
                  :target-after (with-current-buffer
                                    (find-file-noselect target-file 'nowarn)
                                  (buffer-string))))
      (kill-buffer src)
      (kill-buffer (find-file-noselect target-file 'nowarn)))
    (unless (equal before-src (ast--file-string source-file))
      (error "org-refile trial wrote the source fixture: %s" source-file))
    (unless (equal before-tgt (ast--file-string target-file))
      (error "org-refile trial wrote the target fixture: %s" target-file))
    result))

(defun ast--refile-apply (source-file target-file plan)
  "Apply a bridge PLAN to the fixture bytes in memory (the app's pure function).
Return (:source :target) strings: delete source lines [rangeStart,rangeEnd),
insert target text at line (terminator added for an unterminated last line)."
  (let* ((rs (plist-get (plist-get plan :source) :rangeStart))
         (re (plist-get (plist-get plan :source) :rangeEnd))
         (line (plist-get (plist-get plan :target) :line))
         (text (plist-get (plist-get plan :target) :text))
         (sraw (ast--file-string source-file))
         (traw (ast--file-string target-file))
         (src (concat (substring sraw 0 (ast--line-offset sraw rs))
                      (substring sraw (ast--line-offset sraw re))))
         (n (with-temp-buffer (insert-file-contents-literally target-file)
                              (count-lines (point-min) (point-max))))
         (at (min line n))
         (toff (ast--line-offset traw at))
         (sep (if (and (= at n) (> n 0) (not (string-suffix-p "\n" traw))) "\n" ""))
         (tgt (concat (substring traw 0 toff) sep text (substring traw toff))))
    (list :source src :target tgt)))

(defun ast--refile-cross-check (desc source-file source-line target-file target-line params)
  "Compare a refile/plan proposal with real org-refile on the fixtures.
Applying the plan in memory must reproduce org's resulting source AND target."
  (let* ((proposal (ast--refile params))
         (real (ast--refile-trial source-file source-line target-file target-line))
         (applied (and proposal (ast--refile-apply source-file target-file proposal))))
    (ast--check (concat desc " (proposal returned)") proposal)
    (ast--equal (concat desc " (source == real org-refile)")
                (plist-get real :source-after) (plist-get applied :source))
    (ast--equal (concat desc " (target == real org-refile)")
                (plist-get real :target-after) (plist-get applied :target))))

(defun ast--file-string (file)
  "Literal contents of FILE as a string (for byte-unchanged assertions)."
  (with-temp-buffer (insert-file-contents-literally file) (buffer-string)))

(defun ast--file-sha (file)
  "sha256 hex of FILE's literal bytes (matches the app's FileFingerprint)."
  (with-temp-buffer (insert-file-contents-literally file)
                    (secure-hash 'sha256 (current-buffer))))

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
      (ast--check "hello reports bridge version 8 (config/set)"
                  (string-match-p "andromacs-bridge 8" (plist-get hello :engineVersion)))
      (ast--check "status reports bridge version 8"
                  (string-match-p "andromacs-bridge 8" (plist-get status :engineVersion)))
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
                      "Написать отчёт" (alist-get 'title roundtrip)))

        ;; Index/scan parity (T-245, S-042 FR-1.4): the empty-query agenda
        ;; must equal a direct scan in composition, order, dates and todo.
        ;; The first call above was cold (index populated on demand); the
        ;; second is warm and must be served from the index without a scan.
        (ast--check "empty query populates the in-memory index"
                    (gethash "planning.org" andromacs-bridge--index))
        (let ((scan (ast--scan-agenda)))
          (ast--equal "agenda/build empty query == direct scan (cold)"
                      scan entries)
          (ast--equal "agenda/build empty query == direct scan (warm index)"
                      scan (ast--entries json)))
        (let ((orig (symbol-function 'andromacs-bridge--headlines))
              (scans 0))
          (cl-letf (((symbol-function 'andromacs-bridge--headlines)
                     (lambda (&rest args)
                       (setq scans (1+ scans))
                       (apply orig args))))
            (ast--entries json))
          (ast--equal "warm empty-query agenda does not re-scan files" 0 scans))))

    ;; --- agenda/build cold/warm budget (T-245, S-042 FR-1.5) --------------
    ;; FR-1.5 budgets the SHIPPED method: DEFAULT limits (2000 entries /
    ;; 60 000 bytes), sequence clrhash -> cold call -> warm call.
    ;; FR-1.5 budget 100 ms (ред. T-245: пол ~55 мс, разброс эмулятора) --
    ;; amended by primary 2026-11-23 (50->100): the ~55 ms walk floor on this
    ;; corpus made 50 ms flaky (45.6-68.0).  The informational lines below (no
    ;; assert) separate the remaining costs: the full walk without the
    ;; truncation loop (lifted limits) and the default-limit walk on a FULLY
    ;; warm index -- a default-limit cold call truncates at 2000 entries and
    ;; never indexes files past the cut, while the app's file/index pipeline
    ;; warms every file.
    (let ((json "{\"jsonrpc\":\"2.0\",\"id\":3,\"method\":\"agenda/build\",\"params\":{\"query\":\"\"}}"))
      (clrhash andromacs-bridge--index)
      (let* ((start (float-time))
             (cold (ast--result json))
             (cold-ms (* 1000 (- (float-time) start))))
        (ast--check "cold agenda/build returns entries"
                    (> (length (plist-get cold :entries)) 0))
        (let* ((start (float-time))
               (warm (ast--result json))
               (warm-ms (* 1000 (- (float-time) start))))
          (ast--say (format "# agenda/build DEFAULT limits: cold %.1f ms, warm %.1f ms (FR-1.5 budget 100 ms, ред. T-245: пол ~55 мс, разброс эмулятора)\n"
                            cold-ms warm-ms))
          (ast--check "warm agenda/build (default limits) fits the 100 ms budget (FR-1.5)"
                      (<= warm-ms 100.0))
          (ast--check "warm agenda/build still returns entries"
                      (> (length (plist-get warm :entries)) 0))))
      ;; Informational only: lifted limits (full walk, no truncation loop)...
      (let ((andromacs-bridge-max-response-bytes 10000000)
            (andromacs-bridge-entry-limit 100000))
        (clrhash andromacs-bridge--index)
        (ast--result json)
        (let* ((start (float-time))
               (lifted (ast--result json))
               (lifted-ms (* 1000 (- (float-time) start))))
          (ast--say (format "# info: warm lifted limits %.1f ms\n" lifted-ms))))
      ;; ...then default limits on the fully warm index (production state).
      (let* ((start (float-time))
             (defwarm (ast--result json))
             (defwarm-ms (* 1000 (- (float-time) start))))
        (ast--say (format "# info: warm default limits on fully warm index %.1f ms (entries %d)\n"
                          defwarm-ms (length (plist-get defwarm :entries))))))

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

    ;; --- agenda mtime freshness (T-245, S-042 FR-1.4) ---------------------
    ;; An external edit of a staged mirror file must invalidate its index
    ;; entry: mtime differs -> `--cached-headlines' re-reads the file.  The
    ;; fixture is bridge-only (emacs/tests/fixtures/agenda-mtime.org); the
    ;; edit touches the staged copy, never the repository fixture.  Limits
    ;; are lifted so the entry count is exact (no truncation boundary).
    (let ((andromacs-bridge-max-response-bytes 10000000)
          (andromacs-bridge-entry-limit 100000))
      (let* ((root (andromacs-bridge--mirror-root))
             (file (expand-file-name "agenda-mtime.org" root))
             (json "{\"jsonrpc\":\"2.0\",\"id\":17,\"method\":\"agenda/build\",\"params\":{\"query\":\"\"}}")
             (before (ast--entries json))
             (original-line 2)
             (original (ast--find before "agenda-mtime.org" original-line)))
        (ast--check "mtime fixture: original entry is indexed" original)
        (let* ((mtime (nth 5 (file-attributes file)))
               (text (ast--file-string file))
               (fresh-line (with-temp-buffer
                             (insert text "\n* TODO Fresh external edit\n")
                             (goto-char (point-min))
                             (search-forward "* TODO Fresh external edit")
                             (1- (line-number-at-pos)))))
          (with-temp-file file
            (insert text "\n* TODO Fresh external edit\n"))
          ;; Explicit mtime shift: filesystem granularity can swallow a
          ;; same-second write; do not rely on sleep (task risk note).
          (set-file-times file (time-add mtime 10))
          (let* ((after (ast--entries json))
                 (fresh (ast--find after "agenda-mtime.org" fresh-line)))
            (ast--check "mtime freshness: external edit appears in agenda" fresh)
            (ast--equal "mtime freshness: new entry keeps its todo"
                        "TODO" (plist-get fresh :todo))
            (ast--equal "mtime freshness: new entry keeps its title"
                        "Fresh external edit" (plist-get fresh :title))
            (ast--equal "mtime freshness: entry count grew by exactly one"
                        (1+ (length before)) (length after))
            (ast--check "mtime freshness: original entry is kept"
                        (ast--find after "agenda-mtime.org" original-line))))))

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

    ;; --- config/set: org-tags-exclude-from-inheritance (S-054, T-299) ----
    ;; Fixture tags-inherit.org (0-based lines):
    ;;   0 * Archived parent :ARCHIVE:project:
    ;;   1 ** Child one                      (no local tag)
    ;;   2 ** Child two :project:            (local tag)
    ;;   3 * Plain parent :work:
    ;;   4 ** Plain child                    (no local tag)
    ;; The org default is ("ARCHIVE"): `ARCHIVE' is not inherited.
    (let ((restore (lambda ()
                     (ast--result
                      (json-serialize
                       (list :jsonrpc "2.0" :id 60 :method "config/set"
                             :params (list :tagsExcludeFromInheritance
                                           (vector "ARCHIVE"))))))))
      (unwind-protect
          (progn
            ;; Default exclusion: ARCHIVE is NOT inherited by Child one/two.
            (ast--equal "tags-exclude default: +ARCHIVE matches the parent only"
                        '(0) (ast--outline-lines "tags-inherit.org" "+ARCHIVE"))
            (ast--equal "tags-exclude default: +project inherits to children"
                        '(0 1 2) (ast--outline-lines "tags-inherit.org" "+project"))
            (ast--equal "tags-exclude default: +work inherits"
                        '(3 4) (ast--outline-lines "tags-inherit.org" "+work"))
            (ast--equal "tags-exclude default: -ARCHIVE does not drop the children"
                        '(1 2 3 4) (ast--outline-lines "tags-inherit.org" "-ARCHIVE"))
            ;; A custom list: project is excluded, so Child one drops out.
            (ast--equal "config/set with a custom list answers ok"
                        t (plist-get
                           (ast--result
                            (json-serialize
                             (list :jsonrpc "2.0" :id 61 :method "config/set"
                                   :params (list :tagsExcludeFromInheritance
                                                 (vector "ARCHIVE" "project")))))
                           :ok))
            (ast--equal "config/set custom: +project keeps parent and local tag only"
                        '(0 2) (ast--outline-lines "tags-inherit.org" "+project"))
            ;; Idempotent: the same list again is still ok.
            (ast--equal "config/set is idempotent"
                        t (plist-get
                           (ast--result
                            (json-serialize
                             (list :jsonrpc "2.0" :id 62 :method "config/set"
                                   :params (list :tagsExcludeFromInheritance
                                                 (vector "ARCHIVE" "project")))))
                           :ok))
            ;; An empty list: nothing is excluded, ARCHIVE is inherited.
            (ast--equal "config/set empty list answers ok"
                        t (plist-get
                           (ast--result
                            (json-serialize
                             (list :jsonrpc "2.0" :id 63 :method "config/set"
                                   :params (list :tagsExcludeFromInheritance (vector)))))
                           :ok))
            (ast--equal "tags-exclude empty: +ARCHIVE inherits to children"
                        '(0 1 2) (ast--outline-lines "tags-inherit.org" "+ARCHIVE"))
            ;; Invalid params are -32602 and never change the variable.
            (ast--equal "config/set without the key is -32602" -32602
                        (ast--error-code
                         "{\"jsonrpc\":\"2.0\",\"id\":64,\"method\":\"config/set\",\"params\":{}}"))
            (ast--equal "config/set with a non-array is -32602" -32602
                        (ast--error-code
                         "{\"jsonrpc\":\"2.0\",\"id\":65,\"method\":\"config/set\",\"params\":{\"tagsExcludeFromInheritance\":\"ARCHIVE\"}}"))
            (ast--equal "config/set with a non-string element is -32602" -32602
                        (ast--error-code
                         "{\"jsonrpc\":\"2.0\",\"id\":66,\"method\":\"config/set\",\"params\":{\"tagsExcludeFromInheritance\":[1]}}"))
            (ast--equal "config/set with an invalid tag is -32602" -32602
                        (ast--error-code
                         "{\"jsonrpc\":\"2.0\",\"id\":67,\"method\":\"config/set\",\"params\":{\"tagsExcludeFromInheritance\":[\"bad:tag\"]}}")))
        (funcall restore))
      ;; The restore above put the org default back.
      (ast--equal "tags-exclude restored to the default after the block"
                  '(0) (ast--outline-lines "tags-inherit.org" "+ARCHIVE")))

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
    ;; export/run is implemented since bridge 5 (T-096); a genuinely unknown
    ;; method keeps the -32601 regression check.
    (ast--equal "unknown method is -32601" -32601
                (ast--error-code
                 "{\"jsonrpc\":\"2.0\",\"id\":14,\"method\":\"no/such-method\",\"params\":{}}"))
    (ast--equal "broken JSON is -32700" -32700
                (ast--error-code "{\"jsonrpc\":\"2.0\",\"id\":"))
    (ast--equal "missing file is rejected without prompting" -32602
                (ast--error-code
                 "{\"jsonrpc\":\"2.0\",\"id\":15,\"method\":\"file/index\",\"params\":{\"path\":\"absent.org\",\"hash\":\"x\",\"revision\":1}}"))

    ;; --- capture/render (T-094, ADR-0023, S-016 US-21/FR-6) ---------------
    ;; The engine only computes a proposal {insert, line}; it never writes the
    ;; target.  CAS compares revision/hash against state.tsv.  The self-test
    ;; writes state.tsv as fixture setup (the manifest, never a .org file); the
    ;; bridge itself only reads it.
    (let* ((root (andromacs-bridge--mirror-root))
           (simple (expand-file-name "simple.org" root))
           (sha (ast--file-sha simple))
           (size (nth 7 (file-attributes simple)))
           (before (ast--file-string simple))
           (total-lines (with-temp-buffer (insert-file-contents-literally simple)
                                          (count-lines (point-min) (point-max))))
           ;; OLP insertion goes to the END of the target's subtree, like
           ;; org-capture file+olp (verified on GNU Emacs 31.1): after the
           ;; last non-blank line of the subtree, before trailing blanks.
           ;; "First Subsection" (level 2) owns the level-3 child below; its
           ;; subtree ends at "Deepest headline in this file." (1-based 14),
           ;; so the 0-based insertion line is 14.
           (olp-end-line (with-temp-buffer (insert-file-contents-literally simple)
                                           (goto-char (point-min))
                                           (search-forward "Deepest headline in this file.")
                                           (line-number-at-pos)))
           ;; "Introduction" has a body but no children: its subtree ends at
           ;; the body line (1-based 5).
           (intro-end-line (with-temp-buffer (insert-file-contents-literally simple)
                                             (goto-char (point-min))
                                             (search-forward "This file exercises")
                                             (line-number-at-pos)))
           ;; Dedicated OLP fixture: target with planning + :PROPERTIES:
           ;; drawer + body + child headline (staged by the runner from
           ;; emacs/tests/fixtures/, NOT from the shared golden corpus).
           (olp-file (expand-file-name "capture-olp.org" root))
           (olp-sha (ast--file-sha olp-file))
           (olp-size (nth 7 (file-attributes olp-file)))
           (olp-before (ast--file-string olp-file))
           ;; Subtree of "* Target" ends at "Child body." (1-based 13).
           (olp-target-end-line (with-temp-buffer (insert-file-contents-literally olp-file)
                                                  (goto-char (point-min))
                                                  (search-forward "Child body.")
                                                  (line-number-at-pos))))
      ;; Track simple.org and capture-olp.org at revision 5 so CAS has a
      ;; baseline.  Fixture setup only: the manifest, never a .org file.
      (with-temp-file (expand-file-name "state.tsv" root)
        (insert "andromacs-mirror-state\t1\n")
        (insert "nextRevision\t6\n")
        (insert (format "file\tsimple.org\t%s\t%d\t-\t5\t1700000000000\n" sha size))
        (insert (format "file\tcapture-olp.org\t%s\t%d\t-\t5\t1700000000000\n"
                        olp-sha olp-size))
        (insert (format "file\trefile-source.org\t%s\t%d\t-\t5\t1700000000000\n"
                        (ast--file-sha (expand-file-name "refile-source.org" root))
                        (nth 7 (file-attributes (expand-file-name "refile-source.org" root)))))
        (insert (format "file\trefile-target.org\t%s\t%d\t-\t5\t1700000000000\n"
                        (ast--file-sha (expand-file-name "refile-target.org" root))
                        (nth 7 (file-attributes (expand-file-name "refile-target.org" root)))))
        (insert (format "file\trefile-last.org\t%s\t%d\t-\t5\t1700000000000\n"
                        (ast--file-sha (expand-file-name "refile-last.org" root))
                        (nth 7 (file-attributes (expand-file-name "refile-last.org" root)))))
        (insert (format "file\trefile-empty.org\t%s\t%d\t-\t5\t1700000000000\n"
                        (ast--file-sha (expand-file-name "refile-empty.org" root))
                        (nth 7 (file-attributes (expand-file-name "refile-empty.org" root))))))

      ;; Success: end of file, %t/%u expand, title becomes the headline.
      ;; Org parity (T-094 round 3): simple.org separates headings with blank
      ;; lines and ends on a non-blank line, so org-capture's auto blank-line
      ;; rule (`org-blank-before-new-entry' heading=auto) prepends one blank
      ;; line to an EOF entry -- verified against real org-capture below.
      (let ((result (ast--capture (list :path "simple.org" :template "%t body %u"
                                        :title "My entry" :revision 5 :hash sha))))
        (ast--check "capture/render returns a proposal" result)
        (ast--equal "capture/render appends at end of file" total-lines
                    (plist-get result :line))
        (ast--check "capture/render title becomes the headline (org auto blank line)"
                    (string-prefix-p "\n* My entry\n" (plist-get result :insert)))
        (ast--check "capture/render expands %t to an active timestamp"
                    (string-match-p "<[0-9][0-9][0-9][0-9]-[0-9][0-9]-[0-9][0-9]"
                                    (plist-get result :insert)))
        (ast--check "capture/render expands %u to an inactive timestamp"
                    (string-match-p "\\[[0-9][0-9][0-9][0-9]-[0-9][0-9]-[0-9][0-9]"
                                    (plist-get result :insert)))
        (ast--check "capture/render fragment ends with a newline"
                    (string-suffix-p "\n" (plist-get result :insert))))

      ;; OLP position: end of the target's subtree (org-capture file+olp
      ;; semantics, Emacs 31.1), NOT right after the headline line — that
      ;; would detach the target's planning line / :PROPERTIES: drawer.
      (let ((result (ast--capture (list :path "simple.org" :template "captured"
                                        :title "Sub" :revision 5 :hash sha
                                        :olp ["First Section" "First Subsection"]))))
        (ast--equal "capture/render OLP inserts at the end of the target subtree"
                    olp-end-line (plist-get result :line)))
      (let ((result (ast--capture (list :path "simple.org" :template "captured"
                                        :title "Sub" :revision 5 :hash sha
                                        :olp ["Introduction"]))))
        (ast--equal "capture/render OLP childless target inserts after its body"
                    intro-end-line (plist-get result :line)))
      (let ((result (ast--capture (list :path "simple.org" :template "captured"
                                        :title "Sub" :revision 5 :hash sha
                                        :olp ["Second Section"]))))
        (ast--equal "capture/render OLP last subtree inserts at end of file"
                    total-lines (plist-get result :line)))

      ;; Target with planning + :PROPERTIES: drawer + body + child: the
      ;; proposal must land AFTER the whole subtree, and applying it must
      ;; leave the planning line and drawer right below the target headline.
      (let* ((result (ast--capture (list :path "capture-olp.org" :template "captured"
                                         :title "Sub" :revision 5 :hash olp-sha
                                         :olp ["Target"])))
             (line (plist-get result :line))
             (fragment (plist-get result :insert))
             ;; Simulate the app's insertAtLine in memory (no file write):
             ;; insert the fragment before 0-based LINE.
             (merged (and line fragment
                          (with-temp-buffer
                            (insert-file-contents-literally olp-file)
                            (goto-char (point-min))
                            (forward-line line)
                            (insert fragment)
                            (buffer-string)))))
        (ast--equal "capture/render OLP keeps planning/drawer: position after subtree"
                    olp-target-end-line line)
        (ast--check "capture/render OLP planning+drawer stay right after the headline"
                    (and merged
                         (string-match-p
                          (concat "\\* Target\n"
                                  "SCHEDULED:[^\n]*\n"
                                  ":PROPERTIES:\n"
                                  ":ID:[^\n]*\n"
                                  ":Effort:[^\n]*\n"
                                  ":END:\n")
                          merged)))
        (ast--check "capture/render OLP fragment lands after the child body (as a child)"
                    (and merged
                         (string-match-p "Child body\\.\n\\*\\* Sub\ncaptured\n"
                                         merged)))
        (ast--check "capture/render OLP sibling headline still follows the fragment"
                    (and merged
                         (string-match-p "captured\n\n\\* Sibling" merged))))
      (ast--equal "capture/render OLP render leaves the fixture byte-unchanged"
                  olp-before (ast--file-string olp-file))

      ;; --- Headline-level parity (T-094 round 3) --------------------------
      ;; org-capture-place-entry pastes the fragment via org-paste-subtree:
      ;; the entry becomes a CHILD of the OLP target (level = target + 1) and
      ;; the whole fragment tree shifts with it.  Plain fragments keep their
      ;; text and land at the end of the target's OWN body, before the first
      ;; child (org-capture-place-plain-text).  Ground truth: real org-capture
      ;; on GNU Emacs 31.1 / org 9.8.7 (cross-checked below).
      (let* ((result (ast--capture (list :path "simple.org" :template "captured"
                                         :title "Sub" :revision 5 :hash sha
                                         :olp ["First Section" "First Subsection"])))
             (line (plist-get result :line))
             (fragment (plist-get result :insert))
             (merged (and line fragment
                          (with-temp-buffer
                            (insert-file-contents-literally simple)
                            (goto-char (point-min))
                            (forward-line line)
                            (insert fragment)
                            (buffer-string)))))
        (ast--check "capture/render level-2 target demotes the entry to level 3"
                    (string-prefix-p "*** Sub\n" fragment))
        (ast--equal "capture/render level-2 target keeps the subtree-end position"
                    olp-end-line line)
        (ast--check "capture/render level-2 target: heading at target+1 in place"
                    (and merged
                         (string-match-p
                          "Deepest headline in this file\\.\n\\*\\*\\* Sub\ncaptured\n\n\\*\\* Second Subsection"
                          merged))))
      (let ((result (ast--capture (list :path "simple.org" :template "captured"
                                        :title "Sub" :revision 5 :hash sha
                                        :olp ["First Section" "First Subsection"
                                              "First Level-3 Headline"]))))
        (ast--check "capture/render level-3 target demotes the entry to level 4"
                    (string-prefix-p "**** Sub\n" (plist-get result :insert))))
      ;; Fragment with its own subtree: the WHOLE tree shifts (+1 under a
      ;; level-1 target); the child stays nested under the entry.
      (let* ((result (ast--capture (list :path "capture-olp.org"
                                         :template "* X\n** Y\nchild body\n"
                                         :revision 5 :hash olp-sha
                                         :olp ["Target"])))
             (line (plist-get result :line))
             (fragment (plist-get result :insert))
             (merged (and line fragment
                          (with-temp-buffer
                            (insert-file-contents-literally olp-file)
                            (goto-char (point-min))
                            (forward-line line)
                            (insert fragment)
                            (buffer-string)))))
        (ast--equal "capture/render subtree fragment shifts as a whole tree"
                    "** X\n*** Y\nchild body\n" fragment)
        (ast--equal "capture/render subtree fragment keeps the subtree-end position"
                    olp-target-end-line line)
        (ast--check "capture/render subtree fragment keeps planning/drawer in place"
                    (and merged
                         (string-match-p
                          (concat "\\* Target\n"
                                  "SCHEDULED:[^\n]*\n"
                                  ":PROPERTIES:\n"
                                  ":ID:[^\n]*\n"
                                  ":Effort:[^\n]*\n"
                                  ":END:\n")
                          merged)))
        (ast--check "capture/render subtree fragment keeps the child nested"
                    (and merged
                         (string-match-p "Child body\\.\n\\*\\* X\n\\*\\*\\* Y\nchild body\n"
                                         merged)))
        (ast--check "capture/render subtree fragment: sibling still follows"
                    (and merged
                         (string-match-p "child body\n\n\\* Sibling" merged))))
      ;; Fragment already at target+1 (level 2 under a level-1 target): no shift.
      (let ((result (ast--capture (list :path "capture-olp.org"
                                        :template "** X\nbody\n"
                                        :revision 5 :hash olp-sha
                                        :olp ["Target"]))))
        (ast--equal "capture/render level-2 fragment under level-1 target is unchanged"
                    "** X\nbody\n" (plist-get result :insert)))
      ;; Plain fragment (no headline): verbatim, at the end of the target's
      ;; own text BEFORE its first child -- not at the end of the subtree.
      (let* ((result (ast--capture (list :path "capture-olp.org"
                                         :template "plain note\n"
                                         :revision 5 :hash olp-sha
                                         :olp ["Target"])))
             (line (plist-get result :line))
             (fragment (plist-get result :insert))
             (plain-end-line (with-temp-buffer
                               (insert-file-contents-literally olp-file)
                               (goto-char (point-min))
                               (search-forward "Body line two.")
                               (line-number-at-pos)))
             (merged (and line fragment
                          (with-temp-buffer
                            (insert-file-contents-literally olp-file)
                            (goto-char (point-min))
                            (forward-line line)
                            (insert fragment)
                            (buffer-string)))))
        (ast--equal "capture/render plain OLP keeps the fragment verbatim"
                    "plain note\n" fragment)
        (ast--equal "capture/render plain OLP lands before the first child"
                    plain-end-line line)
        (ast--check "capture/render plain OLP keeps planning/drawer in place"
                    (and merged
                         (string-match-p
                          (concat "\\* Target\n"
                                  "SCHEDULED:[^\n]*\n"
                                  ":PROPERTIES:\n")
                          merged)))
        (ast--check "capture/render plain OLP precedes the child headline"
                    (and merged
                         ;; The blank line before the child stays: org deletes
                         ;; it, a pure line insertion cannot (documented).
                         (string-match-p "Body line two\\.\nplain note\n\n\\*\\* Child"
                                         merged))))
      ;; Plain at EOF: verbatim, no auto blank line (org adds it for entries only).
      (let ((result (ast--capture (list :path "simple.org" :template "plain note\n"
                                        :revision 5 :hash sha))))
        (ast--equal "capture/render plain EOF keeps the fragment verbatim"
                    "plain note\n" (plist-get result :insert))
        (ast--equal "capture/render plain EOF appends at end of file"
                    total-lines (plist-get result :line)))
      ;; EOF entry: level is always 1 -- a level-2 fragment is promoted.
      (let ((result (ast--capture (list :path "simple.org" :template "** X\nbody\n"
                                        :revision 5 :hash sha))))
        (ast--check "capture/render EOF promotes a level-2 fragment to level 1"
                    (string-prefix-p "\n* X\nbody\n" (plist-get result :insert))))
      ;; Invalid fragment tree (shallower headline after a deeper one): org
      ;; refuses it (org-capture-verify-tree); the bridge answers -32602.
      (ast--equal "capture/render invalid subtree fragment is -32602" -32602
                  (ast--capture-error (list :path "capture-olp.org"
                                            :template "** X\n* Y\n"
                                            :revision 5 :hash olp-sha
                                            :olp ["Target"])))
      (ast--equal "capture/render level cases leave the fixture byte-unchanged"
                  olp-before (ast--file-string olp-file))

      ;; Annotation feeds %a.
      (let ((result (ast--capture (list :path "simple.org" :template "%a"
                                        :title "Ann" :revision 5 :hash sha
                                        :annotation "plain note"))))
        (ast--check "capture/render %a expands the annotation"
                    (string-match-p "plain note" (plist-get result :insert))))

      ;; The engine must NOT write the target file.
      (ast--capture (list :path "simple.org" :template "x" :title "T"
                          :revision 5 :hash sha))
      (ast--equal "capture/render leaves the file byte-unchanged" before
                  (ast--file-string simple))
      (ast--check "capture/render leaves no lockfile in the mirror"
                  (null (directory-files root nil "\\`\\.#")))

      ;; --- Cross-check vs REAL org-capture (T-094 round 3) ----------------
      ;; Ground truth: run org-capture itself on the same fixtures (:no-save t
      ;; keeps every trial in memory) and require the proposal's insert text
      ;; and line to equal org's inserted region.  Covers the level matrix:
      ;; OLP levels 1/2, subtree shift, plain-before-first-child, EOF entry
      ;; (auto blank line), EOF plain, EOF level promotion.
      (ast--cross-check "capture/render vs org: OLP level-1 entry"
                        olp-file 'entry "* Sub\ncaptured\n" '("Target")
                        (list :path "capture-olp.org" :template "captured"
                              :title "Sub" :revision 5 :hash olp-sha
                              :olp ["Target"]))
      (ast--cross-check "capture/render vs org: OLP subtree fragment"
                        olp-file 'entry "* X\n** Y\nchild body\n" '("Target")
                        (list :path "capture-olp.org"
                              :template "* X\n** Y\nchild body\n"
                              :revision 5 :hash olp-sha :olp ["Target"]))
      (ast--cross-check "capture/render vs org: OLP plain before first child"
                        olp-file 'plain "plain note\n" '("Target")
                        (list :path "capture-olp.org" :template "plain note\n"
                              :revision 5 :hash olp-sha :olp ["Target"]))
      (ast--cross-check "capture/render vs org: OLP level-2 target"
                        simple 'entry "* Sub\ncaptured\n"
                        '("First Section" "First Subsection")
                        (list :path "simple.org" :template "captured"
                              :title "Sub" :revision 5 :hash sha
                              :olp ["First Section" "First Subsection"]))
      (ast--cross-check "capture/render vs org: EOF entry auto blank line"
                        simple 'entry "* Sub\ncaptured\n" nil
                        (list :path "simple.org" :template "captured"
                              :title "Sub" :revision 5 :hash sha))
      (ast--cross-check "capture/render vs org: EOF plain"
                        simple 'plain "plain note\n" nil
                        (list :path "simple.org" :template "plain note\n"
                              :revision 5 :hash sha))
      (ast--cross-check "capture/render vs org: EOF level-2 fragment promoted"
                        simple 'entry "** X\nbody\n" nil
                        (list :path "simple.org" :template "** X\nbody\n"
                              :revision 5 :hash sha))
      (ast--equal "real org-capture trials leave simple.org byte-unchanged"
                  before (ast--file-string simple))
      (ast--equal "real org-capture trials leave capture-olp.org byte-unchanged"
                  olp-before (ast--file-string olp-file))
      (ast--check "real org-capture trials leave no lockfile in the mirror"
                  (null (directory-files root nil "\\`\\.#")))

      ;; CAS refusals (no proposal, no write).
      (ast--equal "capture/render wrong revision is -32604" -32604
                  (ast--capture-error (list :path "simple.org" :template "x"
                                            :title "T" :revision 4 :hash sha)))
      (ast--equal "capture/render wrong hash is -32604" -32604
                  (ast--capture-error (list :path "simple.org" :template "x"
                                            :title "T" :revision 5 :hash "deadbeef")))
      (ast--equal "capture/render untracked file is -32604" -32604
                  (ast--capture-error (list :path "unicode.org" :template "x"
                                            :title "T" :revision 1 :hash sha)))
      (ast--equal "capture/render CAS refusal leaves file unchanged" before
                  (ast--file-string simple))

      ;; Path / template / target validation.
      (ast--equal "capture/render unsafe path is -32001" -32001
                  (ast--capture-error (list :path "../etc/passwd" :template "x"
                                            :title "T" :revision 5 :hash sha)))
      (ast--equal "capture/render missing file is -32602" -32602
                  (ast--capture-error (list :path "absent.org" :template "x"
                                            :title "T" :revision 5 :hash sha)))
      (ast--equal "capture/render prompt template is -32602" -32602
                  (ast--capture-error (list :path "simple.org" :template "%^{Prompt}"
                                            :title "T" :revision 5 :hash sha)))
      (ast--equal "capture/render sexp template is -32602" -32602
                  (ast--capture-error (list :path "simple.org" :template "%(+ 1 2)"
                                            :title "T" :revision 5 :hash sha)))
      (ast--equal "capture/render file-insertion template is -32602" -32602
                  (ast--capture-error (list :path "simple.org" :template "%[somefile]"
                                            :title "T" :revision 5 :hash sha)))
      (ast--equal "capture/render %A with link annotation is -32602 (no prompt)" -32602
                  (ast--capture-error (list :path "simple.org" :template "%A"
                                            :title "T" :revision 5 :hash sha
                                            :annotation "[[file:f.org][Desc]]")))
      (ast--equal "capture/render unknown OLP is -32602" -32602
                  (ast--capture-error (list :path "simple.org" :template "x"
                                            :title "T" :revision 5 :hash sha
                                            :olp ["No Such Headline"])))
      (ast--equal "capture/render blank template is -32602" -32602
                  (ast--capture-error (list :path "simple.org" :template ""
                                            :title "T" :revision 5 :hash sha))))

    ;; --- refile/plan (T-095, ADR-0023, S-016 US-22/FR-6) ------------------
    ;; The engine returns a move plan {source:{rangeStart,rangeEnd},
    ;; target:{line,text}}; it never writes either file.  CAS guards BOTH
    ;; files against state.tsv.  Cross-checks apply the plan in memory and
    ;; require the result to equal REAL org-refile on the same fixtures.
    (let* ((root (andromacs-bridge--mirror-root))
           (rf-source (expand-file-name "refile-source.org" root))
           (rf-source-sha (ast--file-sha rf-source))
           (rf-source-before (ast--file-string rf-source))
           (rf-target (expand-file-name "refile-target.org" root))
           (rf-target-sha (ast--file-sha rf-target))
           (rf-target-before (ast--file-string rf-target))
           (rf-last (expand-file-name "refile-last.org" root))
           (rf-last-sha (ast--file-sha rf-last))
           (rf-last-before (ast--file-string rf-last))
           (rf-empty (expand-file-name "refile-empty.org" root))
           (rf-empty-sha (ast--file-sha rf-empty))
           (simple (expand-file-name "simple.org" root))
           (sha (ast--file-sha simple))
           (before (ast--file-string simple))
           (base (ast--refile-params "refile-source.org" 5 "refile-target.org" 2
                                     rf-source-sha rf-target-sha)))
      ;; Basic plan: "* Moved" (line 5, L2 subtree) -> "* Target" (line 2, L1).
      (let ((plan (ast--refile base)))
        (ast--check "refile/plan returns a plan" plan)
        (ast--equal "refile/plan source range covers subtree + trailing blanks"
                    '(5 15) (list (plist-get (plist-get plan :source) :rangeStart)
                                  (plist-get (plist-get plan :source) :rangeEnd)))
        (ast--equal "refile/plan inserts before the target's next sibling"
                    14 (plist-get (plist-get plan :target) :line))
        (ast--check "refile/plan moved root stays at target level + 1 (L2)"
                    (string-prefix-p "** Moved\n"
                                     (plist-get (plist-get plan :target) :text)))
        (ast--check "refile/plan keeps the child nested (L3)"
                    (string-match-p "\n\\*\\*\\* Child\nchild body\n"
                                    (plist-get (plist-get plan :target) :text))))
      ;; Applying the plan keeps the target's planning/drawer in place and the
      ;; sibling after the moved subtree (byte simulation, no file write).
      (let* ((plan (ast--refile base))
             (merged (plist-get (ast--refile-apply rf-source rf-target plan) :target)))
        (ast--check "refile/plan target planning+drawer stay after the headline"
                    (string-match-p
                     "\\* Target\nSCHEDULED:[^\n]*\n:PROPERTIES:\n:ID:[^\n]*\n:Effort:[^\n]*\n:END:\n"
                     merged))
        (ast--check "refile/plan moved subtree lands after the target child body"
                    (string-match-p "Child body\\.\n\n\\*\\* Moved\n" merged))
        (ast--check "refile/plan target sibling still follows the moved subtree"
                    (string-match-p "child body\n\n\\* Sibling" merged)))

      ;; Cross-checks vs REAL org-refile (ground truth, T-095).
      (ast--refile-cross-check "refile/plan vs org: L2 subtree -> L1 target"
                               rf-source 5 rf-target 2 base)
      (ast--refile-cross-check "refile/plan vs org: L1 -> L1 target (demote)"
                               rf-source 2 rf-target 2
                               (ast--refile-params "refile-source.org" 2
                                                   "refile-target.org" 2
                                                   rf-source-sha rf-target-sha))
      (ast--refile-cross-check "refile/plan vs org: -> L2 target (simple.org)"
                               rf-source 5 simple 9
                               (ast--refile-params "refile-source.org" 5
                                                   "simple.org" 9
                                                   rf-source-sha sha))
      (ast--refile-cross-check "refile/plan vs org: -> L3 target (simple.org)"
                               rf-source 5 simple 12
                               (ast--refile-params "refile-source.org" 5
                                                   "simple.org" 12
                                                   rf-source-sha sha))
      (ast--refile-cross-check "refile/plan vs org: -> file root (level 1)"
                               rf-source 5 rf-target -1
                               (ast--refile-params "refile-source.org" 5
                                                   "refile-target.org" -1
                                                   rf-source-sha rf-target-sha))
      (ast--refile-cross-check "refile/plan vs org: last subtree -> L1 target"
                               rf-source 15 rf-target 2
                               (ast--refile-params "refile-source.org" 15
                                                   "refile-target.org" 2
                                                   rf-source-sha rf-target-sha))
      (ast--refile-cross-check "refile/plan vs org: no-final-newline source"
                               rf-last 5 rf-target 2
                               (ast--refile-params "refile-last.org" 5
                                                   "refile-target.org" 2
                                                   rf-last-sha rf-target-sha))
      (ast--refile-cross-check "refile/plan vs org: -> empty file root"
                               rf-source 2 rf-empty -1
                               (ast--refile-params "refile-source.org" 2
                                                   "refile-empty.org" -1
                                                   rf-source-sha rf-empty-sha))

      ;; CAS refusals on EITHER file (no plan, no write).
      (ast--equal "refile/plan wrong source revision is -32604" -32604
                  (ast--refile-error (plist-put (copy-sequence base) :sourceRevision 4)))
      (ast--equal "refile/plan wrong target hash is -32604" -32604
                  (ast--refile-error (plist-put (copy-sequence base) :targetHash "deadbeef")))
      (ast--equal "refile/plan untracked target is -32604" -32604
                  (ast--refile-error
                   (ast--refile-params "refile-source.org" 5 "unicode.org" 0
                                       rf-source-sha sha)))
      ;; Same-file refusal (AC-7): honest -32602 with a native-refile hint.
      (ast--equal "refile/plan same file is -32602" -32602
                  (ast--refile-error
                   (ast--refile-params "refile-source.org" 5 "refile-source.org" 2
                                       rf-source-sha rf-source-sha)))
      (ast--equal "refile/plan same file carries reason same-file" "same-file"
                  (ast--refile-error-reason
                   (ast--refile-params "refile-source.org" 5 "refile-source.org" 2
                                       rf-source-sha rf-source-sha)))
      ;; Not-a-headline source/target lines.
      (ast--equal "refile/plan source body line is -32602" -32602
                  (ast--refile-error (plist-put (copy-sequence base) :sourceLine 6)))
      (ast--equal "refile/plan target body line is -32602" -32602
                  (ast--refile-error (plist-put (copy-sequence base) :targetLine 3)))
      ;; Path / missing-file validation.
      (ast--equal "refile/plan unsafe path is -32001" -32001
                  (ast--refile-error (plist-put (copy-sequence base) :sourcePath "../etc/passwd")))
      (ast--equal "refile/plan missing file is -32602" -32602
                  (ast--refile-error (plist-put (copy-sequence base) :sourcePath "absent.org")))
      ;; Payload guard (OQ-046): bind the budget low to trip it on a normal
      ;; subtree; the refusal carries reason too-large and a native hint.
      (let ((andromacs-bridge-max-plan-bytes 10))
        (ast--equal "refile/plan oversized subtree is -32602" -32602
                    (ast--refile-error base))
        (ast--equal "refile/plan oversized carries reason too-large" "too-large"
                    (ast--refile-error-reason base)))

      ;; The engine must NOT write any file.
      (ast--equal "refile/plan leaves source byte-unchanged"
                  rf-source-before (ast--file-string rf-source))
      (ast--equal "refile/plan leaves target byte-unchanged"
                  rf-target-before (ast--file-string rf-target))
      (ast--equal "refile/plan leaves no-final-newline source byte-unchanged"
                  rf-last-before (ast--file-string rf-last))
      (ast--equal "refile/plan leaves simple.org byte-unchanged"
                  before (ast--file-string simple))
      (ast--check "refile/plan leaves no lockfile in the mirror"
                  (null (directory-files root nil "\\`\\.#"))))

    ;; --- export/run (T-096, ADR-0023 §3, S-016 US-23/FR-11) ---------------
    ;; The engine exports html/txt (ox-html/ox-ascii) into a NEW temp file
    ;; inside .exports/ whose path the APP generates; the source is only
    ;; read.  The self-test creates .exports/ as fixture setup (the app owns
    ;; the directory) and uses the bridge-only fixture export-source.org.
    (let* ((root (andromacs-bridge--mirror-root))
           (exports-dir (expand-file-name ".exports" root))
           (src (expand-file-name "export-source.org" root))
           (before (ast--file-string src))
           (html-out ".exports/export-selftest.html")
           (txt-out ".exports/export-selftest.txt")
           (html-file (expand-file-name html-out root))
           (txt-file (expand-file-name txt-out root)))
      (make-directory exports-dir t)
      ;; HTML: success, non-empty, utf-8, org export rules.
      (let ((result (ast--export (ast--export-params "export-source.org" "html" html-out))))
        (ast--check "export/run html returns a result" result)
        (ast--equal "export/run html echoes the app-generated outputPath"
                    html-out (plist-get result :outputPath))
        (ast--check "export/run html wrote the temp file" (file-regular-p html-file))
        (let ((content (and (file-regular-p html-file)
                            (with-temp-buffer (insert-file-contents html-file)
                                              (buffer-string)))))
          (ast--check "export/run html output is non-empty"
                      (and content (> (length content) 0)))
          (ast--check "export/run html is an html document"
                      (and content (string-match-p "<html" content)))
          (ast--check "export/run html keeps the document title (org rules)"
                      (and content (string-match-p "Экспорт-фикстура" content)))
          (ast--check "export/run html keeps cyrillic body (utf-8)"
                      (and content (string-match-p "Привет, мир" content)))
          (ast--check "export/run html exports the headline"
                      (and content (string-match-p "Первый раздел" content)))
          ;; Babel is a non-goal (S-016 §3): a :exports results block must
          ;; NOT be evaluated — the concatenated marker never appears; the
          ;; code itself exports verbatim.
          (ast--check "export/run html does not evaluate babel"
                      (and content (not (string-match-p "EVALMARKER" content))))
          (ast--check "export/run html keeps the src block code verbatim"
                      (and content (string-match-p "EVAL" content)))
          ;; A broken file link must not fail the export.
          (ast--check "export/run html tolerates a broken link"
                      (and content (string-match-p "несуществующий файл" content)))))
      ;; TXT: success, non-empty, utf-8.
      (let ((result (ast--export (ast--export-params "export-source.org" "txt" txt-out))))
        (ast--check "export/run txt returns a result" result)
        (ast--equal "export/run txt echoes outputPath" txt-out (plist-get result :outputPath))
        (ast--check "export/run txt wrote the temp file" (file-regular-p txt-file))
        (let ((content (and (file-regular-p txt-file)
                            (with-temp-buffer (insert-file-contents txt-file)
                                              (buffer-string)))))
          (ast--check "export/run txt output is non-empty"
                      (and content (> (length content) 0)))
          (ast--check "export/run txt keeps cyrillic (utf-8)"
                      (and content (string-match-p "Привет, мир" content)))
          (ast--check "export/run txt keeps the headline"
                      (and content (string-match-p "Первый раздел" content)))))
      ;; The source must stay byte-unchanged by both exports.
      (ast--equal "export/run leaves the source byte-unchanged"
                  before (ast--file-string src))
      ;; Refusals: existing output file (no overwrites, ADR-0023 §3).
      (ast--equal "export/run existing outputPath is -32001" -32001
                  (ast--export-error (ast--export-params "export-source.org" "html" html-out)))
      ;; Outside .exports/ (mirror root, another dir, nested subdir).
      (ast--equal "export/run output outside .exports is -32001" -32001
                  (ast--export-error
                   (ast--export-params "export-source.org" "html" "export-out.html")))
      (ast--equal "export/run output in another dir is -32001" -32001
                  (ast--export-error
                   (ast--export-params "export-source.org" "html" "sub/export-out.html")))
      (ast--equal "export/run nested .exports subdir is -32001" -32001
                  (ast--export-error
                   (ast--export-params "export-source.org" "html" ".exports/sub/x.html")))
      ;; Unsafe paths (traversal/absolute).
      (ast--equal "export/run traversal outputPath is -32001" -32001
                  (ast--export-error
                   (ast--export-params "export-source.org" "html" ".exports/../evil.html")))
      (ast--equal "export/run absolute outputPath is -32001" -32001
                  (ast--export-error
                   (ast--export-params "export-source.org" "html" "/tmp/evil.html")))
      (ast--equal "export/run unsafe source path is -32001" -32001
                  (ast--export-error
                   (ast--export-params "../etc/passwd" "html" ".exports/x.html")))
      ;; Formats outside v1 (owner decision, OQ-029).
      (ast--equal "export/run latex is -32602" -32602
                  (ast--export-error
                   (ast--export-params "export-source.org" "latex" ".exports/x.html")))
      (ast--equal "export/run pdf is -32602" -32602
                  (ast--export-error
                   (ast--export-params "export-source.org" "pdf" ".exports/x.pdf")))
      ;; Missing source / missing outputPath.
      (ast--equal "export/run missing source is -32602" -32602
                  (ast--export-error
                   (ast--export-params "absent.org" "html" ".exports/x.html")))
      (ast--equal "export/run missing outputPath is -32602" -32602
                  (ast--export-error (list :path "export-source.org" :format "html")))
      ;; Refusals wrote nothing: only the two success files exist.
      (ast--equal "export/run refusals create no files"
                  '("export-selftest.html" "export-selftest.txt")
                  (sort (directory-files exports-dir nil "\\`[^.]") #'string<))
      (ast--equal "export/run refusals leave the source byte-unchanged"
                  before (ast--file-string src))
      (ast--check "export/run leaves no lockfile in the mirror"
                  (null (directory-files root nil "\\`\\.#"))))

    ;; --- clock/table (T-258, S-045 FR-C1) ---------------------------------
    ;; Read-only org-clocktable report.  Parity ground truth: the DIRECT org
    ;; dynamic-block writer on the same files/params (ast--clocktable-direct).
    ;; The fixtures are bridge-only (emacs/tests/fixtures/clock-*.org); the
    ;; live-data file is staged by the test itself (today's date, the mtime
    ;; precedent) — the repository fixtures stay static.
    (let* ((root (andromacs-bridge--mirror-root))
           (basic (expand-file-name "clock-basic.org" root))
           (empty (expand-file-name "clock-empty.org" root))
           (basic-before (ast--file-string basic))
           (empty-before (ast--file-string empty)))
      ;; Cold/warm informational timing (NFR-3: the cold call loads org-clock
      ;; and scans; no assert — the numbers go to the task report).
      (let* ((start (float-time))
             (cold (ast--clock (ast--clock-params "clock-basic.org" "today")))
             (cold-ms (* 1000 (- (float-time) start)))
             (start (float-time))
             (warm (ast--clock (ast--clock-params "clock-basic.org" "today")))
             (warm-ms (* 1000 (- (float-time) start))))
        (ast--say (format "# clock/table: cold %.1f ms, warm %.1f ms (NFR-3, informational)\n"
                          cold-ms warm-ms))
        (ast--check "clock/table cold call returns a table"
                    (and cold (stringp (plist-get cold :table))))
        (ast--check "clock/table warm call returns the same table"
                    (equal (plist-get cold :table) (plist-get warm :table))))
      ;; Parity with direct org-clocktable: scope file, both blocks.  The
      ;; fixture dates are in the past, so the tables are org's zero tables —
      ;; parity must hold regardless (composition AND text).
      (dolist (block '("today" "thisweek"))
        (let ((result (ast--clock (ast--clock-params "clock-basic.org" block)))
              (direct (ast--clocktable-direct (list basic) block "day")))
          (ast--check (format "clock/table scope=file block=%s returns a result" block)
                      result)
          (ast--equal (format "clock/table scope=file block=%s == direct org-clocktable" block)
                      direct (plist-get result :table))
          (ast--equal (format "clock/table block=%s is not truncated" block)
                      :false (plist-get result :truncated))))
      ;; Empty CLOCK data: org's zero table, NOT an error (FR-C1.4).
      (let ((result (ast--clock (ast--clock-params "clock-empty.org" "today"))))
        (ast--check "clock/table empty CLOCK returns a result" result)
        (ast--check "clock/table empty CLOCK is org's zero table"
                    (string-match-p "\\*0:00\\*" (plist-get result :table)))
        (ast--equal "clock/table empty CLOCK == direct org-clocktable"
                    (ast--clocktable-direct (list empty) "today" "day")
                    (plist-get result :table)))
      ;; Legacy compact closes (T-276): andromacs used to write same-day
      ;; closes as `--HH:MM', which org-clock-sum ignores.  The bridge must
      ;; expand them in memory (full timestamp, next day when the close is
      ;; earlier) and leave the mirror untouched.
      (let* ((compact (expand-file-name "clock-compact.org" root))
             (compact-before (ast--file-string compact))
             (expanded (andromacs-bridge--clocktable-expanded-text compact)))
        (ast--check "clock/table expands legacy compact same-day close"
                    (and expanded
                         (string-match-p
                          "CLOCK: \\[2026-03-02 Mon 09:00\\]--\\[2026-03-02 10:30\\]"
                          expanded)))
        (ast--check "clock/table expands legacy compact cross-midnight close to next day"
                    (and expanded
                         (string-match-p
                          "CLOCK: \\[2026-03-03 Tue 23:30\\]--\\[2026-03-04 00:30\\]"
                          expanded)))
        (ast--check "clock/table leaves native full close untouched"
                    (and expanded
                         (string-match-p
                          "CLOCK: \\[2026-03-04 Wed 08:00\\]--\\[2026-03-04 Wed 09:15\\] =>  1:15"
                          expanded)))
        (ast--equal "clock/table leaves clock-compact byte-unchanged"
                    compact-before (ast--file-string compact)))
      ;; Live data: stage a file with TODAY's clocks (fixture setup on the
      ;; staged mirror only).  block today must sum them; scope all must show
      ;; the per-file rows; step day writes the daily-report headers.
      (let* ((today (format-time-string "%Y-%m-%d"))
             (dow (format-time-string "%a"))
             (live (expand-file-name "clock-live.org" root))
             (live-text (format "#+TITLE: clock-live (staged today fixture)

* TODO Live task
:LOGBOOK:
CLOCK: [%s %s 09:00]--[%s %s 10:30] =>  1:30
:END:

** Sub live
:LOGBOOK:
CLOCK: [%s %s 11:00]--[%s %s 12:00] =>  1:00
:END:
" today dow today dow today dow today dow)))
        (with-temp-file live (insert live-text))
        (let ((result (ast--clock (ast--clock-params "clock-live.org" "today"))))
          (ast--check "clock/table today sums the live clocks (2:30)"
                      (string-match-p "\\*2:30\\*" (plist-get result :table)))
          (ast--check "clock/table today keeps the headline"
                      (string-match-p "Live task" (plist-get result :table)))
          (ast--check "clock/table step day writes the daily report header"
                      (string-match-p "Daily report:" (plist-get result :table)))
          (ast--equal "clock/table live today == direct org-clocktable"
                      (ast--clocktable-direct (list live) "today" "day")
                      (plist-get result :table)))
        ;; scope all: every mirror file, multifile table with the file rows.
        (let* ((all-now (mapcar #'andromacs-bridge--file-name
                                (andromacs-bridge--org-files)))
               (result (ast--clock (ast--clock-params "all" "today"))))
          (ast--check "clock/table scope=all returns a result" result)
          (ast--check "clock/table scope=all shows the live file row"
                      (string-match-p "clock-live\\.org" (plist-get result :table)))
          (ast--equal "clock/table scope=all == direct org-clocktable"
                      (ast--clocktable-direct all-now "today" "day")
                      (plist-get result :table)))
        ;; thisweek with live data: the week contains today's clocks.
        (let ((result (ast--clock (ast--clock-params "clock-live.org" "thisweek")))
              (direct (ast--clocktable-direct (list live) "thisweek" "day")))
          (ast--check "clock/table thisweek sums the live clocks (2:30)"
                      (string-match-p "\\*2:30\\*" (plist-get result :table)))
          (ast--equal "clock/table live thisweek == direct org-clocktable"
                      direct (plist-get result :table)))
        ;; Staged today data in the legacy compact format: later than the
        ;; scope=all parity check, because the direct org-clocktable ground
        ;; truth deliberately uses the UNNORMALIZED mirror.
        (let* ((compact-live (expand-file-name "clock-compact-live.org" root))
               (canonical-live (expand-file-name
                                "clock-compact-live.org"
                                (expand-file-name "sub" root)))
               (compact-text
                (format "* TODO Live compact\n:LOGBOOK:\nCLOCK: [%s %s 09:00]--10:30\nCLOCK: [%s %s 11:00]--12:00\n:END:\n"
                        today dow today dow))
               (canonical-text
                (format "* TODO Live compact\n:LOGBOOK:\nCLOCK: [%s %s 09:00]--[%s %s 10:30] =>  1:30\nCLOCK: [%s %s 11:00]--[%s %s 12:00] =>  1:00\n:END:\n"
                        today dow today dow today dow today dow)))
          (with-temp-file compact-live (insert compact-text))
          (with-temp-file canonical-live (insert canonical-text))
          (let ((result (ast--clock (ast--clock-params "clock-compact-live.org" "today")))
                (direct (ast--clocktable-direct (list canonical-live) "today" "day")))
            (ast--check "clock/table legacy compact today sums the live clocks (2:30)"
                        (and result
                             (string-match-p "\\*2:30\\*" (plist-get result :table))))
            (ast--equal "clock/table legacy compact == direct org-clocktable on canonical copy"
                        direct (plist-get result :table)))
          (ast--equal "clock/table leaves the staged compact file byte-unchanged"
                      compact-text (ast--file-string compact-live)))
        ;; Optional step: omitted and explicit day are identical; null too.
        (ast--equal "clock/table omitted step defaults to day"
                    (plist-get (ast--clock (ast--clock-params "clock-live.org" "today")) :table)
                    (plist-get (ast--clock (ast--clock-params "clock-live.org" "today" "day")) :table))
        ;; Byte budget (FR-C1.3): bind it low to trip truncation on a normal
        ;; table; the kept prefix fits and is non-empty.
        (let ((andromacs-bridge-max-response-bytes 400))
          (let ((result (ast--clock (ast--clock-params "all" "thisweek"))))
            (ast--equal "clock/table over-budget table sets truncated" t
                        (plist-get result :truncated))
            (ast--check "clock/table truncated response fits the budget"
                        (<= (string-bytes (json-serialize result))
                            andromacs-bridge-max-response-bytes))
            (ast--check "clock/table truncated table is non-empty"
                        (> (length (plist-get result :table)) 0))))
        ;; Stale-buffer pattern (T-245): a visiting buffer with OLD content
        ;; must not hide an external edit — the bridge drops unmodified scan
        ;; caches and re-reads the disk.
        (let* ((stale (expand-file-name "clock-stale.org" root))
               (original (ast--file-string basic)))
          (with-temp-file stale (insert original))
          (let ((mtime (nth 5 (file-attributes stale)))
                (added (format "\n* TODO Fresh clock\n:LOGBOOK:\nCLOCK: [%s %s 13:00]--[%s %s 14:00] =>  1:00\n:END:\n"
                               today dow today dow))
                ;; Visit the stale copy FIRST (the buffer caches the old text).
                (buf (find-file-noselect stale 'nowarn)))
            (with-temp-file stale (insert original added))
            (set-file-times stale (time-add mtime 10))
            (let ((result (ast--clock (ast--clock-params "clock-stale.org" "today"))))
              (ast--check "clock/table re-reads an externally edited file (stale buffer)"
                          (string-match-p "Fresh clock" (plist-get result :table)))
              (ast--check "clock/table stale re-read sums the new clock (1:00)"
                          (string-match-p "\\*1:00\\*" (plist-get result :table))))
            (kill-buffer buf)))
        ;; Validation (FR-C1.4): broken scope/block/step → -32602, unsafe
        ;; path → -32001 (S-008 path rules).
        (ast--equal "clock/table missing scope is -32602" -32602
                    (ast--clock-error (list :block "today")))
        (ast--equal "clock/table empty scope is -32602" -32602
                    (ast--clock-error (ast--clock-params "" "today")))
        (ast--equal "clock/table absent scope file is -32602" -32602
                    (ast--clock-error (ast--clock-params "absent.org" "today")))
        (ast--equal "clock/table traversal scope is -32001" -32001
                    (ast--clock-error (ast--clock-params "../etc/passwd" "today")))
        (ast--equal "clock/table absolute scope is -32001" -32001
                    (ast--clock-error (ast--clock-params "/etc/passwd" "today")))
        (ast--equal "clock/table broken block is -32602" -32602
                    (ast--clock-error (ast--clock-params "clock-basic.org" "yesterday")))
        (ast--equal "clock/table missing block is -32602" -32602
                    (ast--clock-error (list :scope "clock-basic.org")))
        (ast--equal "clock/table broken step is -32602" -32602
                    (ast--clock-error (ast--clock-params "clock-basic.org" "today" "week")))
        ;; The engine must NOT write any fixture.
        (ast--equal "clock/table leaves clock-basic byte-unchanged"
                    basic-before (ast--file-string basic))
        (ast--equal "clock/table leaves clock-empty byte-unchanged"
                    empty-before (ast--file-string empty))
        (ast--check "clock/table leaves no lockfile in the mirror"
                    (null (directory-files root nil "\\`\\.#")))))

    (ast--say (format "1..%d\n" andromacs-bridge-self-test--checks))
    (ast--say (format "# %d checks, %d failures\n"
                      andromacs-bridge-self-test--checks
                      andromacs-bridge-self-test--failures))
    (kill-emacs (if (zerop andromacs-bridge-self-test--failures) 0 1))))

(ast--run)

;;; andromacs-bridge-self-test.el ends here
