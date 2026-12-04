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

;; Sidecar for the andromacs app (protocol S-008: JSON-RPC 2.0 over NDJSON on
;; stdin/stdout).  Started as:
;;
;;   emacs -Q --batch -l andromacs-bridge.el
;;
;; Nothing is read from the terminal: in batch mode Emacs reads a line from
;; standard input with `read-string', and answers with
;; `send-string-to-terminal' (which flushes), so every request gets exactly
;; one response line.  Diagnostics go to stderr only; stdout carries the
;; protocol and nothing else.
;;
;; Methods (S-008 + S-011):
;;
;;   hello          handshake, protocol 1
;;   status         availability, bridge version, index size
;;   agenda/build   active TODO entries (or an org MATCH query) from the mirror;
;;                  an empty query is served from the in-memory index (S-042)
;;   file/index     (re)parse one mirror file into the in-memory index
;;   file/changed   re-index a changed mirror file
;;   outline/query  headlines of one file, filtered by an org MATCH query
;;   capture/render fill an org-capture template + simulate its placement
;;                  (position and headline levels; a write *proposal*;
;;                  the engine never writes, ADR-0023)
;;   refile/plan    extract a subtree by Org rules + simulate org-refile's
;;                  cut/paste (removal range, insertion line/text, levels;
;;                  a write *proposal* for TWO files; never writes, ADR-0023)
;;   export/run     export one mirror file as html/txt (ox-html/ox-ascii)
;;                  into a NEW temp file inside `.exports/' (the app picks
;;                  the path; the source is only read, ADR-0023 §3)
;;   clock/table    read-only org-clocktable report (scope file/all, block
;;                  today/thisweek, step day) as ASCII text (S-045, T-258)
;;   config/set     apply app settings to Org: the list of tags that are not
;;                  inherited in a MATCH scan (S-054, bridge 8)
;;   cancel         no-op (everything is synchronous)
;;   shutdown       reply, then exit
;;
;; The mirror is the only source of data: the working directory is
;; `filesDir/mirror', the mirror root is its single child that carries
;; `state.tsv', and paths on the wire are relative to that root.  File
;; *contents* never travel over the protocol (ADR-0006); the bridge reads the
;; mirror itself.
;;
;; Query syntax is org's own MATCH language (`org-map-entries'), e.g.
;; `TODO="WAITING"', `+work-home', `LEVEL=2'.  An empty query means "every
;; heading"; `agenda/build' then keeps active TODO entries only, matching the
;; native agenda (S-007/T-048).  "Active" is per the file's own `#+TODO:'
;; workflow: a state done in that file is dropped (T-232, S-021 FR-5).  A
;; malformed query is answered with -32602 so the app can fall back to its
;; native path and say so.

;;; Code:

(require 'json)
(require 'subr-x)
(require 'cl-lib)

(define-error 'andromacs-bridge-unsupported "Method not supported")
(define-error 'andromacs-bridge-invalid-path "Path not in allowed root")
(define-error 'andromacs-bridge-invalid-params "Invalid params")
(define-error 'andromacs-bridge-conflict "Revision/hash conflict")

(defconst andromacs-bridge-protocol-version "1"
  "Protocol version implemented by this bridge (S-008).")

(defconst andromacs-bridge-version "8"
  "Bridge implementation version, reported by `hello'/`status'.
2 = semantic methods from S-011 (agenda/index/outline).
3 = capture/render write-proposal (ADR-0023, T-094): the engine fills an
org-capture template and computes an insertion position, but never writes.
4 = refile/plan write-proposal (ADR-0023, T-095): the engine extracts a subtree
and simulates org-refile's cut/paste for two files, but never writes.
5 = export/run (ADR-0023 §3, T-096): html/txt export into a NEW temp file
inside `.exports/' — the bridge's only write; the source is only read.
6 = agenda/build (empty query) from the in-memory index (S-042 FR-1, T-245).
7 = clock/table read-only org-clocktable report (S-045 FR-C1, T-258): ASCII
time table over one mirror file or the whole mirror, block today/thisweek.
8 = config/set: org-tags-exclude-from-inheritance (S-054, T-299) — the list of
tags that child headlines do not inherit in an org MATCH scan.")

(defconst andromacs-bridge-entry-limit 2000
  "Upper bound on entries built for one response (S-011 FR-3).
A secondary, byte-based bound is applied before answering: the protocol caps a
message at 64 KiB (S-008, `PayloadGuard'), so a 2000-entry agenda would be
rejected by the client.  Truncation is reported via the `truncated' field.")

(defconst andromacs-bridge-max-response-bytes 60000
  "Byte budget for one JSON-RPC result (protocol cap is 64 KiB).")

(defconst andromacs-bridge-max-plan-bytes 16384
  "Byte budget for a refile/plan's moved text (16 KiB, OQ-046 / T-095).
A larger subtree is refused with -32602 (reason `too-large') and a hint to use
the native refile; the app's PayloadGuard shares this budget.")

(defvar andromacs-bridge-autostart t
  "When nil, loading this file does not start the request loop.
The self-test binds this to nil to call the handlers directly.")

(defvar andromacs-bridge--index (make-hash-table :test #'equal)
  "Mirror path -> plist (:revision :hash :mtime :headlines).")

(defvar andromacs-bridge--mirror-root nil
  "Absolute mirror root, resolved lazily from `default-directory'.")

(defvar andromacs-bridge--org-ready nil
  "Non-nil once `org' has been required (keeps `hello' cheap).")

;; The sidecar is a long-lived batch process answering synchronous requests.
;; A higher GC threshold keeps full-heap collections out of the agenda hot
;; path so request latency stays predictable (T-245, S-042 FR-1.5): the
;; default 800 KB fires a collection every few agenda/build calls on a large
;; mirror, adding ~150 ms pauses.  16 MB bounds the garbage ceiling while
;; letting a warm agenda call run collection-free.
(setq gc-cons-threshold 16000000)

;;; Runtime environment ------------------------------------------------------

(defun andromacs-bridge--prepare-temp-directory ()
  "Point Emacs' temporary directory at a writable place.
The binary was configured for the Termux prefix, whose temp dir does not exist
inside the app sandbox; org (org-persist, org-element caching) needs one."
  (let* ((env (getenv "TMPDIR"))
         (default temporary-file-directory)
         (dir (cond
               ((and env (file-directory-p env)) env)
               ((and default (file-directory-p default)) default)
               ((and (getenv "HOME")
                     (file-directory-p (getenv "HOME")))
                (expand-file-name ".andromacs-tmp/" (getenv "HOME")))
               (t nil))))
    (when dir
      (unless (file-directory-p dir) (make-directory dir t))
      (setq temporary-file-directory (file-name-as-directory dir)))))

;;; Output ------------------------------------------------------------------

(defun andromacs-bridge--write (object)
  "Serialize OBJECT and write it as one flushed NDJSON line to stdout.
Keys are plain symbols (as produced by `json-parse-string' with `alist');
`json-serialize' writes them without a colon."
  (send-string-to-terminal
   (concat (json-serialize object) "\n")))

(defun andromacs-bridge--error (id code message &optional data)
  "Send a JSON-RPC error response for request ID.
Optional DATA is a plist serialized as the error's `data' member (additive;
used by refile/plan to mark `same-file'/`too-large' refusals, T-095)."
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

;;; Mirror access -----------------------------------------------------------

(defun andromacs-bridge--org ()
  "Load org on first use (it is part of the bundled lisp tree)."
  (unless andromacs-bridge--org-ready
    (require 'org)
    (require 'org-element)
    ;; S-054 FR-1: the app's default non-inherited list is (\"ARCHIVE\") and it
    ;; is re-sent by `config/set' after every hello.  org 9.8 ships the
    ;; variable as nil (ARCHIVE inherited), so a bare scan would differ from
    ;; the app; mirror the app default here when nobody has set it.  A
    ;; non-nil value (user/engine config) is left alone.
    (unless org-tags-exclude-from-inheritance
      (setq org-tags-exclude-from-inheritance '("ARCHIVE")))
    (setq andromacs-bridge--org-ready t)))

(defun andromacs-bridge--mirror-root ()
  "Return the mirror root directory, or nil when there is none.
The working directory is `filesDir/mirror'; the mirror root is the directory
that owns `state.tsv' (the manifest written by the app)."
  (or andromacs-bridge--mirror-root
      (setq andromacs-bridge--mirror-root
            (let ((here (directory-file-name
                         (expand-file-name default-directory))))
              (cond
               ((file-exists-p (expand-file-name "state.tsv" here)) here)
               ((file-directory-p here)
                (car (seq-filter
                      (lambda (dir)
                        (file-exists-p (expand-file-name "state.tsv" dir)))
                      (seq-filter #'file-directory-p
                                  (directory-files here t "\\`[^.]")))))
               (t nil))))))

(defun andromacs-bridge--check-path (path)
  "Validate a mirror-relative PATH and return it (S-008 path rules)."
  (unless (and (stringp path) (not (string-empty-p path)))
    (signal 'andromacs-bridge-invalid-path '("empty path")))
  (when (string-match-p "\\`[/~]" path)
    (signal 'andromacs-bridge-invalid-path
            (list (format "absolute path: %s" path))))
  (when (string-match-p "\\\\" path)
    (signal 'andromacs-bridge-invalid-path
            (list (format "backslash in path: %s" path))))
  (when (string-match-p "\0" path)
    (signal 'andromacs-bridge-invalid-path '("NUL in path")))
  (dolist (segment (split-string path "/"))
    (when (or (string-empty-p segment)
              (string= segment ".")
              (string= segment ".."))
      (signal 'andromacs-bridge-invalid-path
              (list (format "unsafe path segment in %s" path)))))
  path)

(defun andromacs-bridge--file-name (path)
  "Absolute file name for mirror-relative PATH."
  (let ((root (andromacs-bridge--mirror-root)))
    (unless root (error "mirror root not found"))
    (let ((name (expand-file-name (andromacs-bridge--check-path path) root)))
      (unless (string-prefix-p (file-name-as-directory root) name)
        (signal 'andromacs-bridge-invalid-path
                (list (format "path leaves the mirror: %s" path))))
      name)))

(defun andromacs-bridge--org-files ()
  "All `.org' files of the mirror, as paths relative to the mirror root."
  (let ((root (andromacs-bridge--mirror-root)))
    (when root
      (let ((prefix (file-name-as-directory root)))
        (seq-filter
         (lambda (path)
           (and (string-suffix-p ".org" (downcase path))
                ;; Skip dot-directories such as `.conflict-backups'.
                (not (seq-find (lambda (segment)
                                 (string-prefix-p "." segment))
                               (split-string path "/")))))
         (mapcar (lambda (file) (substring file (length prefix)))
                 (directory-files-recursively root "" nil)))))))

;;; Headline extraction ------------------------------------------------------

(defun andromacs-bridge--iso-date (timestamp)
  "ISO `YYYY-MM-DD' for org TIMESTAMP string, or nil."
  (when (and (stringp timestamp) (not (string-empty-p timestamp)))
    (when (string-match "\\([0-9]\\{4\\}\\)-\\([0-9]\\{2\\}\\)-\\([0-9]\\{2\\}\\)"
                        timestamp)
      (format "%s-%s-%s"
              (match-string 1 timestamp)
              (match-string 2 timestamp)
              (match-string 3 timestamp)))))

(defun andromacs-bridge--planning-date (property)
  "Date of planning PROPERTY for the headline at point, or nil.
`org-entry-get' only sees the first planning line, while org files (and the
app's native parser, T-022/T-037) may spread SCHEDULED/DEADLINE over several
consecutive lines; scan that block as well."
  (or (andromacs-bridge--iso-date (org-entry-get nil property))
      (save-excursion
        (forward-line 1)
        (let ((found nil) (lines 0))
          (while (and (not found) (< lines 3)
                      (looking-at "^[ \t]*\\(SCHEDULED\\|DEADLINE\\|CLOSED\\):"))
            (when (looking-at (concat "^[ \t]*" property ":"))
              (setq found (andromacs-bridge--iso-date
                           (buffer-substring (line-beginning-position)
                                             (line-end-position)))))
            (forward-line 1)
            (setq lines (1+ lines)))
          found))))

(defun andromacs-bridge--title-at-point ()
  "Headline title without TODO/priority/tags.
The app's native parser also accepts a trailing `[#A]' marker as priority
(T-021 compromise); strip it so both agenda paths show the same title."
  (let ((title (substring-no-properties (org-get-heading t t t t))))
    (replace-regexp-in-string " \\[#[A-Za-z0-9]+\\]\\'" "" title)))

(defun andromacs-bridge--heading-at-point ()
  "Describe the headline at point as a plist (called by `org-map-entries').
The `:done' flag is captured HERE, inside the file buffer: `org-done-keywords'
holds the done words of the file's own workflow (its `#+TODO:' directive wins
over the default sequence), so `agenda/build' can keep active entries only
per file (T-232, S-021 FR-5).  The flag is internal to the bridge index; the
wire entry format is unchanged."
  (let ((todo (let ((raw (org-get-todo-state)))
                (and raw (substring-no-properties (format "%s" raw))))))
    (list :line (1- (line-number-at-pos))
          :level (org-outline-level)
          :title (andromacs-bridge--title-at-point)
          :todo todo
          :done (and todo
                     (if (bound-and-true-p org-done-keywords)
                         (and (member (upcase todo)
                                      (mapcar #'upcase org-done-keywords))
                              t)
                       ;; Defensive fallback: the classic DONE-only check.
                       (string= (upcase todo) "DONE")))
          :tags (mapcar #'substring-no-properties (org-get-tags nil t))
          ;; DEADLINE wins over SCHEDULED, like the native parser (T-037).
          :date (or (andromacs-bridge--planning-date "DEADLINE")
                    (andromacs-bridge--planning-date "SCHEDULED")))))

(defun andromacs-bridge--headlines (file &optional match)
  "Headlines of FILE as plists, optionally filtered by org MATCH.
MATCH is interpreted by org itself (`org-map-entries'); nil means every
headline.  An invalid match string becomes an `andromacs-bridge-invalid-params'
signal so the caller can report a bad query instead of failing obscurely.

The file list form of SCOPE is used because the sidecar has no visiting buffer
(`org-map-entries' SCOPE \='file requires `buffer-file-name').  The default
TODO keywords mirror the app's native parser (TODO/DONE/NEXT/WAITING); files
with their own `#+TODO:' directive still win."
  (unless (file-regular-p file)
    ;; `find-file' would prompt to create a missing file, which blocks a batch
    ;; sidecar on stdin; fail fast instead.
    (signal 'andromacs-bridge-invalid-params
            (list (format "no such file in mirror: %s" file))))
  (andromacs-bridge--org)
  ;; `org-map-entries' opens FILE with `find-file-noselect', which reuses an
  ;; existing visiting buffer WITHOUT reverting external edits: a stale scan
  ;; cache would hide the very mtime change the index freshness check relies
  ;; on (T-245, S-042 FR-1.4).  The bridge only ever reads files (writes go
  ;; through the app, ADR-0023), so a visiting buffer is an unmodified scan
  ;; cache -- drop it and let the scan re-read the current disk content.
  (let ((buf (get-file-buffer file)))
    (when (and buf (not (buffer-modified-p buf)))
      (kill-buffer buf)))
  (let ((org-inhibit-startup t)
        (org-startup-folded nil)
        (org-agenda-files nil)
        (org-todo-keywords '((sequence "TODO" "NEXT" "WAITING" "|" "DONE"))))
    (condition-case error
        (delq nil (org-map-entries #'andromacs-bridge--heading-at-point
                                   match (list file)))
      (andromacs-bridge-invalid-params (signal (car error) (cdr error)))
      (error
       (signal 'andromacs-bridge-invalid-params
               (list (format "invalid org query %S: %s"
                             match (error-message-string error))))))))

(defun andromacs-bridge--active-p (headline)
  "Non-nil when HEADLINE is an active TODO, mirroring the native agenda.
Done-ness is per the file's own `#+TODO:' workflow (T-232): the `:done' flag
was captured inside the org buffer (`org-done-keywords').  The literal DONE
check stays as a backstop for index entries captured before the flag existed."
  (let ((todo (plist-get headline :todo)))
    (and todo
         (not (plist-get headline :done))
         (not (string= (upcase todo) "DONE")))))

(defun andromacs-bridge--index-file (path hash revision)
  "Parse mirror file PATH into the index and return (:headlines :elapsed-ms).
HASH/REVISION are stored for diagnostics and future freshness checks."
  (let* ((file (andromacs-bridge--file-name path))
         (started (float-time))
         (headlines (andromacs-bridge--headlines file)))
    (puthash path
             (list :hash hash
                   :revision revision
                   :mtime (nth 5 (file-attributes file))
                   :headlines headlines)
             andromacs-bridge--index)
    (list :headlines headlines
          :elapsed-ms (round (* 1000 (- (float-time) started))))))

(defun andromacs-bridge--cached-headlines (path)
  "Headlines for PATH from the index, re-reading the file when it is stale."
  (let ((entry (gethash path andromacs-bridge--index)))
    (if (and entry
             (let ((file (andromacs-bridge--file-name path)))
               (and (file-exists-p file)
                    (equal (nth 5 (file-attributes file))
                           (plist-get entry :mtime)))))
        (plist-get entry :headlines)
      (plist-get (andromacs-bridge--index-file path nil nil) :headlines))))

;;; Response bounding --------------------------------------------------------

(defun andromacs-bridge--result-bytes (key items truncated)
  "Serialized size of a result object with KEY/ITEMS/TRUNCATED."
  (string-bytes
   (json-serialize
    (list key (vconcat items) :truncated (if truncated t :false)))))

(defun andromacs-bridge--bounded (key items)
  "Result plist with KEY/ITEMS, cut down to fit the message budget.
Entries are dropped from the end and `truncated' is set when anything was
dropped: an over-long answer would be a protocol parse error on the client."
  (let* ((keep (length items))
         (truncated nil)
         (size (andromacs-bridge--result-bytes key items truncated)))
    (while (and (> keep 0) (> size andromacs-bridge-max-response-bytes))
      (setq truncated t)
      (setq keep (max 0 (floor (* keep 0.9))))
      (setq size (andromacs-bridge--result-bytes key (seq-take items keep)
                                                 truncated)))
    (list key (vconcat (seq-take items keep))
          :truncated (if truncated t :false))))

;;; Capture render (write proposal, ADR-0023 / T-094) -----------------------
;;
;; `capture/render' fills an org-capture template and simulates org-capture's
;; placement (position AND headline levels, `org-paste-subtree'), returning
;; {insert, line}.  It NEVER writes the target file: the app applies the
;; proposal through its own save pipeline.  A compare-and-swap against
;; state.tsv (revision + hash) guards against a stale preview.

(defun andromacs-bridge--nullable (value)
  "VALUE, but JSON null (the symbol `:null') is normalized to nil."
  (if (eq value :null) nil value))

(defun andromacs-bridge--unescape-path (escaped)
  "Undo the manifest path escaping (\\, TAB, LF, CR) of FileStateStore."
  (let ((out "")
        (i 0)
        (n (length escaped)))
    (while (< i n)
      (let ((c (aref escaped i)))
        (if (and (= c ?\\) (< (1+ i) n))
            (let ((d (aref escaped (1+ i))))
              (setq out (concat out (char-to-string
                                     (cond ((= d ?\\) ?\\)
                                           ((= d ?t) ?\t)
                                           ((= d ?n) ?\n)
                                           ((= d ?r) ?\r)
                                           (t d))))
                    i (+ i 2)))
          (setq out (concat out (char-to-string c))
                i (1+ i)))))
    out))

(defun andromacs-bridge--state-entry (path)
  "Manifest entry for mirror PATH from `state.tsv', as (:hash H :revision N).
Returns nil when the manifest is absent or does not track PATH.  Read-only:
the file is only read, never written (the app owns the manifest)."
  (let* ((root (andromacs-bridge--mirror-root))
         (state (and root (expand-file-name "state.tsv" root))))
    (when (and state (file-regular-p state))
      (with-temp-buffer
        (insert-file-contents state)
        (let ((found nil))
          (dolist (line (split-string (buffer-string) "\n"))
            (unless found
              (when (string-prefix-p "file\t" line)
                (let ((fields (split-string line "\t" nil)))
                  (when (and (>= (length fields) 7)
                             (equal (andromacs-bridge--unescape-path (nth 1 fields))
                                    path))
                    (setq found (list :hash (nth 2 fields)
                                      :revision (string-to-number (nth 5 fields)))))))))
          found)))))

(defun andromacs-bridge--check-cas (path revision hash)
  "Compare-and-swap PATH's REVISION/HASH against the manifest (ADR-0023 §2).
Signals `andromacs-bridge-conflict' (-32604) on any mismatch, before rendering."
  (let ((entry (andromacs-bridge--state-entry path)))
    (unless entry
      (signal 'andromacs-bridge-conflict
              (list (format "file is not tracked in the manifest: %s" path))))
    (unless (and (equal (plist-get entry :revision) revision)
                 (equal (downcase (plist-get entry :hash)) (downcase hash)))
      (signal 'andromacs-bridge-conflict
              (list (format "revision/hash mismatch for %s" path))))))

(defun andromacs-bridge--validate-template (template)
  "Reject template constructs outside the v1 capture scope (OQ-045).
Interactive prompts (%^{}), sexp evaluation %(...) and file insertion %[...]
are not supported; each becomes a clear -32602 instead of a prompt or a hang."
  (cond
   ((string-match-p "%\\^" template)
    (signal 'andromacs-bridge-invalid-params
            '("interactive template prompts (%^{}) are not supported in v1")))
   ((string-match-p "%(" template)
    (signal 'andromacs-bridge-invalid-params
            '("sexp templates %(...) are not supported in v1")))
   ((string-match-p "%\\[" template)
    (signal 'andromacs-bridge-invalid-params
            '("file-insertion templates %[...] are not supported in v1")))))

(defun andromacs-bridge--fill-template (template title annotation)
  "Fill TEMPLATE with `org-capture-fill-template'; return the fragment string.
A non-blank TITLE becomes the entry headline (`* TITLE' above the template
body).  ANNOTATION feeds %a/%A via a dynamically bound `org-capture-plist'.
Any interactive prompt is turned into a -32602 signal (never a hang).  The
cursor marker %? is stripped and a trailing newline is guaranteed.  No file is
written."
  (require 'org-capture)
  (let* ((effective (if (and (stringp title)
                             (not (string-empty-p (string-trim title))))
                        (concat "* " (string-trim title) "\n" template)
                      template))
         (org-capture-plist (list :annotation (or annotation "")
                                  :link ""
                                  :description ""))
         ;; org 9.8's %a reads `org-store-link-plist' :annotation FIRST (before
         ;; the argument or `org-capture-plist'), and `org-capture-fill-template'
         ;; mutates that global.  Bind it so the annotation is honored and the
         ;; side effect stays local to this call.
         (org-store-link-plist (list :annotation (or annotation "") :initial ""))
         (filled
          (cl-letf (((symbol-function 'org-completing-read)
                     (lambda (&rest _)
                       (signal 'andromacs-bridge-invalid-params
                               '("interactive template prompt is not supported in v1")))))
            (org-capture-fill-template effective nil annotation))))
    (setq filled (substring-no-properties filled))
    (setq filled (replace-regexp-in-string "%\\?" "" filled t t))
    (unless (string-suffix-p "\n" filled)
      (setq filled (concat filled "\n")))
    filled))

(defun andromacs-bridge--find-olp (headlines olp)
  "0-based line of the headline whose outline path equals OLP, or nil.
HEADLINES are the bridge's headline plists (:line :level :title); titles are
already stripped of TODO/priority/tags, matching org's outline-path semantics."
  (let ((stack [])
        (found nil))
    (dolist (headline headlines)
      (unless found
        (let* ((level (plist-get headline :level))
               (title (plist-get headline :title))
               (ancestors (seq-take stack (1- level)))
               (path (append (append ancestors nil) (list title))))
          (when (equal path olp)
            (setq found (plist-get headline :line)))
          (setq stack (vconcat ancestors (vector title))))))
    found))

(defun andromacs-bridge--capture-placement (file olp fragment)
  "Simulate org-capture's placement of FRAGMENT in FILE at OLP; return a proposal.
The result is (:insert TEXT :line N): TEXT is the exact text org-capture
would insert and N the 0-based line it lands on, so the app's line-based
insertion reproduces org's placement (levels included).  Read-only: the
simulation runs in a temp buffer holding a copy of FILE's contents; the file
itself is never written.

Placement mirrors `org-capture-place-entry' / `org-capture-place-plain-text'
(org 9.8.7; verified against real `org-capture' on GNU Emacs 31.1, T-094):
- Entry fragment (starts with a headline, `org-outline-regexp-bol'):
  * OLP target: the entry becomes a CHILD of the target -- `org-paste-subtree'
    shifts the whole fragment tree so its first headline is at target level + 1
    (`org-get-valid-level'), and the position is the END of the target's
    subtree (`org-end-of-subtree' with org-capture's arguments), after its
    planning line, drawers, body and children, before trailing blank lines.
    Inserting right after the headline line would detach the target's
    planning/:PROPERTIES: drawer; keeping the fragment's own level would let
    a level-1 entry escape a deeper target to the top level.
  * EOF target (nil OLP): a top-level entry (level 1) at end of file.
  * `org-capture-empty-lines-before' applies org's auto blank-line rule
    (`org-blank-before-new-entry' heading=auto): one blank line is added
    before the entry when the file separates headings with blank lines and
    the insertion point does not already follow one.
- Plain fragment (no headline): inserted verbatim (no level change, no auto
  blank line); OLP target -> end of the target's OWN text, before its first
  child (`outline-next-heading', like `org-capture-place-plain-text'); EOF ->
  end of file.
- `org-capture-empty-lines-after' normalizes trailing blank lines of the
  fragment away (org's default :empty-lines is 0).

Org also deletes pre-existing blank lines around the insertion point; a pure
line insertion cannot delete lines, so those blank lines stay in the file.
The returned region is normalized to a line boundary: when org's insertion
origin sits on an unterminated last line, the leading terminator newline is
dropped from TEXT (the app's `insertAtLine' adds it itself) and N points past
that line."
  (andromacs-bridge--org)
  (require 'org-capture)
  (let ((entry-p (and (string-match-p org-outline-regexp-bol fragment) t)))
    (with-temp-buffer
      (insert-file-contents file)
      (let ((org-inhibit-startup t)
            (org-startup-folded nil)
            (enable-local-variables nil)
            ;; Pin the defaults org-capture relies on: the empty-lines
            ;; functions read `org-capture-plist' (keep it empty), the auto
            ;; blank-line rule reads `org-blank-before-new-entry'.
            (org-capture-plist nil)
            (org-blank-before-new-entry '((heading . auto)
                                          (plain-list-item . auto)))
            (org-odd-levels-only nil)
            ;; `org-paste-subtree' tracks pasted :ID: properties globally;
            ;; the sidecar must not touch the org-id database.
            (org-id-track-globally nil)
            (inhibit-message t)
            (level 1))
        (org-mode)
        ;; Target position, as `org-capture-set-target-location' +
        ;; `org-capture-place-entry'/`-plain-text' compute it.
        (if (null olp)
            (goto-char (point-max))
          (let* ((headlines (andromacs-bridge--headlines file))
                 (line (andromacs-bridge--find-olp headlines olp)))
            (unless line
              (signal 'andromacs-bridge-invalid-params
                      (list (format "outline path not found: %s"
                                    (mapconcat #'identity olp "/")))))
            (goto-char (point-min))
            (forward-line line)
            (if entry-p
                (progn
                  ;; Level is taken ON the target headline, before moving to
                  ;; the end of its subtree (org-capture-place-entry order).
                  (setq level (org-get-valid-level (org-outline-level) 1))
                  (org-end-of-subtree t t))
              (outline-next-heading))))
        ;; Placement itself: the same steps (and org functions) as
        ;; `org-capture-place-entry' / `org-capture-place-plain-text'.
        (let ((origin (point-marker)))
          (unless (bolp) (insert "\n"))
          (if entry-p
              (org-capture-empty-lines-before
               (when (and (org--blank-before-heading-p)
                          (not (org-previous-line-empty-p)))
                 1))
            (org-capture-empty-lines-before))
          (if entry-p
              (condition-case err
                  (org-paste-subtree level fragment 'for-yank)
                (user-error
                 (signal 'andromacs-bridge-invalid-params
                         (list (format "fragment is not a valid org subtree: %s"
                                       (error-message-string err))))))
            (insert fragment)
            (unless (bolp) (insert "\n")))
          (org-capture-empty-lines-after)
          (when entry-p
            (unless (org-at-heading-p) (outline-next-heading)))
          ;; Extract the inserted region (org's kill-region equivalent) and
          ;; normalize it to a whole-line insertion for the app.
          (let ((text (buffer-substring-no-properties origin (point))))
            (if (save-excursion (goto-char origin) (bolp))
                (list :insert text :line (1- (line-number-at-pos origin)))
              ;; Origin on an unterminated last line: TEXT starts with the
              ;; terminator newline that `insertAtLine' supplies itself.
              (list :insert (substring text 1)
                    :line (line-number-at-pos origin)))))))))

(defun andromacs-bridge--handle-capture-render (params)
  "Handle `capture/render': validate, CAS, fill the template, simulate placement.
Returns (:insert STRING :line N) with org-capture's headline-level adaptation
applied to the fragment.  The target file is only read, never written."
  (let* ((path (alist-get 'path params))
         (template (alist-get 'template params))
         (title (andromacs-bridge--nullable (alist-get 'title params)))
         (revision (alist-get 'revision params))
         (hash (alist-get 'hash params))
         (annotation (andromacs-bridge--nullable (alist-get 'annotation params)))
         (olp (andromacs-bridge--nullable (alist-get 'olp params)))
         (file (andromacs-bridge--file-name path))
         ;; Visiting the target for OLP must not leave a lockfile symlink in
         ;; the mirror: capture is strictly read-only on the engine side.
         (create-lockfiles nil))
    (unless (and (stringp template) (not (string-empty-p template)))
      (signal 'andromacs-bridge-invalid-params
              '("template must be a non-empty string")))
    (unless (and (integerp revision) (>= revision 0))
      (signal 'andromacs-bridge-invalid-params
              '("revision must be a non-negative integer")))
    (unless (and (stringp hash) (not (string-empty-p hash)))
      (signal 'andromacs-bridge-invalid-params
              '("hash must be a non-empty string")))
    (unless (file-regular-p file)
      (signal 'andromacs-bridge-invalid-params
              (list (format "no such file in mirror: %s" path))))
    ;; Compare-and-swap BEFORE any rendering (ADR-0023 §2, S-016 FR-6).
    (andromacs-bridge--check-cas path revision hash)
    (andromacs-bridge--validate-template template)
    (let ((olp-list (and olp (append olp nil))))
      (dolist (headline olp-list)
        (unless (and (stringp headline) (not (string-empty-p headline)))
          (signal 'andromacs-bridge-invalid-params
                  '("olp must be a list of non-empty headline strings"))))
      (let* ((insert (andromacs-bridge--fill-template template title annotation))
             (placement (andromacs-bridge--capture-placement file olp-list insert)))
        placement))))

;;; Refile plan (write proposal, ADR-0023 / T-095) --------------------------
;;
;; `refile/plan' extracts the subtree at a source headline and simulates
;; org-refile's cut/paste into a target headline (or the file root), returning
;; {source:{rangeStart,rangeEnd}, target:{line,text}}.  It NEVER writes either
;; file: the app applies the plan through SafSavePipeline.refile (RefileCommit,
;; rollback).  A compare-and-swap against state.tsv guards BOTH files.
;;
;; Parity with real org-refile (org 9.8.7, verified on GNU Emacs 31.1, T-095):
;; - the cut region is the headline plus its whole subtree INCLUDING trailing
;;   blank lines, up to the next heading (`org-end-of-subtree' t t);
;; - the target position is the next sibling heading, else the end of the
;;   target subtree (`org-get-next-sibling' / `org-end-of-subtree'), else EOF;
;;   a file-root target (targetLine -1) appends at EOF;
;; - the moved tree is pasted via `org-paste-subtree' at target level + 1
;;   (`org-get-valid-level'), or level 1 at the file root — the WHOLE tree
;;   shifts (org-demote/org-promote), children stay nested;
;; - `org-align-tags' runs on the pasted headline (org-auto-align-tags), so a
;;   moved headline's tags align exactly as org-refile would;
;; - the subtree's trailing blank lines travel into the target; an unterminated
;;   target last line gets a terminator (the app's insertion adds it too).

(defun andromacs-bridge--refile-plan (source-file source-line target-file target-line)
  "Simulate org-refile of the subtree at 0-based SOURCE-LINE in SOURCE-FILE
into TARGET-FILE at 0-based TARGET-LINE (-1 = file root); return a plan plist
\(:range-start N :range-end N :line N :text S).  Read-only: both simulations run
in temp buffers holding copies of the files; neither file is written.
SOURCE-LINE/TARGET-LINE must be headline lines (else -32602)."
  (andromacs-bridge--org)
  (require 'org-refile)
  ;; org-id must be loaded BEFORE binding `org-id-track-globally' (a defvar
  ;; loading under an active lexical binding of the same name errors).
  (require 'org-id)
  (let (tree range-start range-end)
    ;; Source: the cut region (headline + subtree + trailing blank lines).
    (with-temp-buffer
      (insert-file-contents source-file)
      (let ((org-inhibit-startup t)
            (org-startup-folded nil)
            (enable-local-variables nil)
            (org-id-track-globally nil)
            (org-odd-levels-only nil)
            (inhibit-message t))
        (org-mode)
        (goto-char (point-min))
        (forward-line source-line)
        (unless (org-at-heading-p)
          (signal 'andromacs-bridge-invalid-params
                  '("source line is not a headline")))
        (let ((beg (point)))
          (org-end-of-subtree t t)
          (let ((end (point)))
            (setq tree (buffer-substring-no-properties beg end))
            (setq range-start (1- (line-number-at-pos beg)))
            ;; Whole-line removal range: an unterminated last line is included.
            (setq range-end (if (save-excursion (goto-char end) (bolp))
                                (1- (line-number-at-pos end))
                              (line-number-at-pos end)))))))
    ;; Target: org-refile's placement (position + level + paste + tag align).
    (with-temp-buffer
      (insert-file-contents target-file)
      (let ((org-inhibit-startup t)
            (org-startup-folded nil)
            (enable-local-variables nil)
            (org-id-track-globally nil)
            (org-odd-levels-only nil)
            (org-reverse-note-order nil)
            (org-log-refile nil)
            (org-auto-align-tags t)
            (org-after-refile-insert-hook nil)
            (inhibit-message t)
            (level 1))
        (org-mode)
        (if (< target-line 0)
            (goto-char (point-max))
          (goto-char (point-min))
          (forward-line target-line)
          (unless (org-at-heading-p)
            (signal 'andromacs-bridge-invalid-params
                    '("target line is not a headline")))
          ;; Level is taken ON the target headline (org-refile order).
          (setq level (org-get-valid-level (org-outline-level) 1))
          (goto-char (or (save-excursion (org-get-next-sibling))
                         (org-end-of-subtree t t)
                         (point-max))))
        (let ((origin-pos (point))
              (origin-bolp (bolp)))
          (unless (bolp) (insert "\n"))
          (let ((size-before (buffer-size)))
            (condition-case err
                (org-paste-subtree level tree nil t)
              (user-error
               (signal 'andromacs-bridge-invalid-params
                       (list (format "subtree is not a valid org tree: %s"
                                     (error-message-string err))))))
            ;; org-paste-subtree leaves point at the insertion start (beg).
            (let ((beg (point)))
              (when org-auto-align-tags
                (let ((org-loop-over-headlines-in-active-region nil))
                  (org-align-tags)))
              ;; Everything added/changed is inside the pasted region, so the
              ;; size delta is exactly the inserted text (levels + tag align).
              (let* ((delta (- (buffer-size) size-before))
                     (text (buffer-substring-no-properties beg (+ beg delta)))
                     (line (if origin-bolp
                               (1- (line-number-at-pos beg))
                             ;; Unterminated last line: the app adds the
                             ;; terminator itself; line = original line count.
                             (line-number-at-pos origin-pos))))
                (list :range-start range-start :range-end range-end
                      :line line :text text)))))))))

(defun andromacs-bridge--handle-refile-plan (params)
  "Handle `refile/plan': validate, refuse same-file, CAS both files, simulate.
Returns (:source (:rangeStart N :rangeEnd N) :target (:line N :text S)).
Both files are only read, never written."
  (let* ((source-path (alist-get 'sourcePath params))
         (source-line (alist-get 'sourceLine params))
         (target-path (alist-get 'targetPath params))
         (target-line (alist-get 'targetLine params))
         (source-revision (alist-get 'sourceRevision params))
         (source-hash (alist-get 'sourceHash params))
         (target-revision (alist-get 'targetRevision params))
         (target-hash (alist-get 'targetHash params))
         (create-lockfiles nil))
    (unless (and (integerp source-line) (>= source-line 0))
      (signal 'andromacs-bridge-invalid-params
              '("sourceLine must be a non-negative integer")))
    (unless (and (integerp target-line) (>= target-line -1))
      (signal 'andromacs-bridge-invalid-params
              '("targetLine must be an integer >= -1")))
    (unless (and (integerp source-revision) (>= source-revision 0))
      (signal 'andromacs-bridge-invalid-params
              '("sourceRevision must be a non-negative integer")))
    (unless (and (integerp target-revision) (>= target-revision 0))
      (signal 'andromacs-bridge-invalid-params
              '("targetRevision must be a non-negative integer")))
    (unless (and (stringp source-hash) (not (string-empty-p source-hash)))
      (signal 'andromacs-bridge-invalid-params
              '("sourceHash must be a non-empty string")))
    (unless (and (stringp target-hash) (not (string-empty-p target-hash)))
      (signal 'andromacs-bridge-invalid-params
              '("targetHash must be a non-empty string")))
    ;; Same-file moves are out of v1 scope (AC-7): the native RefileEngine
    ;; handles them; refuse honestly with a hint instead of a two-file commit
    ;; on one path.
    (when (and (stringp source-path) (stringp target-path)
               (string= source-path target-path))
      (signal 'andromacs-bridge-invalid-params
              (list "source and target are the same file; use the native refile for in-file moves"
                    (list :reason "same-file"))))
    (let ((source-file (andromacs-bridge--file-name source-path))
          (target-file (andromacs-bridge--file-name target-path)))
      (unless (file-regular-p source-file)
        (signal 'andromacs-bridge-invalid-params
                (list (format "no such file in mirror: %s" source-path))))
      (unless (file-regular-p target-file)
        (signal 'andromacs-bridge-invalid-params
                (list (format "no such file in mirror: %s" target-path))))
      ;; Compare-and-swap BOTH files BEFORE planning (ADR-0023 §2, FR-6).
      (andromacs-bridge--check-cas source-path source-revision source-hash)
      (andromacs-bridge--check-cas target-path target-revision target-hash)
      (let ((plan (andromacs-bridge--refile-plan
                   source-file source-line target-file target-line)))
        ;; Payload guard (OQ-046): an oversized subtree is refused, not sent.
        (when (> (string-bytes (plist-get plan :text))
                 andromacs-bridge-max-plan-bytes)
          (signal 'andromacs-bridge-invalid-params
                  (list "subtree is too large for Emacs refile (16 KiB limit); use the native refile"
                        (list :reason "too-large"))))
        (list :source (list :rangeStart (plist-get plan :range-start)
                            :rangeEnd (plist-get plan :range-end))
              :target (list :line (plist-get plan :line)
                            :text (plist-get plan :text)))))))

;;; Export run (new temp file only, ADR-0023 §3 / T-096) --------------------
;;
;; `export/run' exports one mirror file as html/txt (ox-html/ox-ascii) into a
;; NEW temp file whose path the APP generates inside `.exports/'.  This is the
;; bridge's only write: the source `.org' is read into a temp buffer and never
;; modified, and the output path is refused unless it is a not-yet-existing
;; file directly inside `.exports/' (no overwrites, no other location).
;; LaTeX/PDF are out of v1 scope (owner decision 2026-11-22, OQ-029).

(defconst andromacs-bridge-exports-directory ".exports"
  "The only directory the bridge may write into (ADR-0023 §3, T-096).
The app owns it: it creates the directory, generates a unique file name and
deletes the temp file after handing the result to the user (SAF).")

(defun andromacs-bridge--export-output-file (output-path)
  "Absolute name of OUTPUT-PATH, guarded for export (ADR-0023 §3).
OUTPUT-PATH must be a mirror-relative path directly inside `.exports/'
(one segment, no subdirectories) naming a file that does NOT exist yet;
anything else signals `andromacs-bridge-invalid-path' (-32001).  The
`.exports' directory itself must already exist — the app creates it."
  (let* ((name (andromacs-bridge--file-name output-path))
         (root (andromacs-bridge--mirror-root))
         (prefix (concat andromacs-bridge-exports-directory "/"))
         (exports-dir (expand-file-name andromacs-bridge-exports-directory root)))
    (unless (and (string-prefix-p prefix output-path)
                 (let ((tail (substring output-path (length prefix))))
                   (and (not (string-empty-p tail))
                        (not (string-match-p "/" tail)))))
      (signal 'andromacs-bridge-invalid-path
              (list (format "output path must be a new file inside %s/: %s"
                            andromacs-bridge-exports-directory output-path))))
    ;; Defence in depth: the resolved parent must be exactly `.exports/'.
    (unless (equal (directory-file-name (file-name-directory name))
                   (directory-file-name exports-dir))
      (signal 'andromacs-bridge-invalid-path
              (list (format "output path leaves %s/: %s"
                            andromacs-bridge-exports-directory output-path))))
    (unless (file-directory-p exports-dir)
      (signal 'andromacs-bridge-invalid-path
              (list (format "%s/ directory is missing in the mirror"
                            andromacs-bridge-exports-directory))))
    (when (file-exists-p name)
      (signal 'andromacs-bridge-invalid-path
              (list (format "output file already exists (no overwrites): %s"
                            output-path))))
    name))

(defun andromacs-bridge--export (source format output)
  "Export SOURCE as FORMAT (\"html\"/\"txt\") into the NEW file OUTPUT.
Read-only on the source: its contents are copied into a temp buffer and
ox-html/ox-ascii produce the result there; the only write is OUTPUT itself
(UTF-8, LF).  Babel evaluation and #+INCLUDE expansion are disabled (S-016
§3 non-goals): src blocks export verbatim, no code runs and no other file
is read during the export."
  (andromacs-bridge--org)
  (require 'ox)
  (if (string= format "html") (require 'ox-html) (require 'ox-ascii))
  (with-temp-buffer
    (insert-file-contents source)
    (let ((org-inhibit-startup t)
          (org-startup-folded nil)
          (enable-local-variables nil)
          (create-lockfiles nil)
          (org-id-track-globally nil)
          ;; Never evaluate src blocks while exporting (S-016 §3: babel is a
          ;; non-goal; evaluation would run user code in the sidecar).
          (org-export-use-babel nil)
          ;; An unresolvable link must not fail the whole export.
          (org-export-with-broken-links t)
          ;; Keep the element cache in memory only: no persist writes.
          (org-element-cache-persistent nil)
          (org-ascii-charset 'utf-8)
          (coding-system-for-write 'utf-8-unix)
          (inhibit-message t)
          (backend (if (string= format "html") 'html 'ascii)))
      (org-mode)
      (let ((result
             ;; #+INCLUDE is a non-goal (S-016 §3): leave the keyword as text
             ;; instead of reading arbitrary files during the export.
             (cl-letf (((symbol-function 'org-export-expand-include-keyword)
                        (lambda (&rest _))))
               ;; org 9.8: (backend &optional subtreep visible-only body-only
               ;; ext-plist) — synchronous, no async argument.
               (org-export-as backend nil nil nil
                              (list :input-file source)))))
        (when (or (null result) (string-empty-p (string-trim result)))
          (signal 'andromacs-bridge-invalid-params
                  '("export produced no content")))
        (with-temp-file output
          (insert result))))))

(defun andromacs-bridge--handle-export-run (params)
  "Handle `export/run': validate, guard the output path, export html/txt.
Returns (:outputPath PATH) — the app-generated temp path, echoed back.
The source file is only read; the only write is the new `.exports/' file."
  (let* ((path (alist-get 'path params))
         (format (alist-get 'format params))
         (output-path (andromacs-bridge--nullable (alist-get 'outputPath params)))
         (create-lockfiles nil))
    (unless (and (stringp format) (member format '("html" "txt")))
      (signal 'andromacs-bridge-invalid-params
              '("format must be html or txt (latex/pdf are not supported)")))
    (unless (and (stringp output-path) (not (string-empty-p output-path)))
      (signal 'andromacs-bridge-invalid-params
              '("outputPath is required (the app generates it inside .exports/)")))
    (let ((source (andromacs-bridge--file-name path))
          (output (andromacs-bridge--export-output-file output-path)))
      (unless (file-regular-p source)
        (signal 'andromacs-bridge-invalid-params
                (list (format "no such file in mirror: %s" path))))
      (andromacs-bridge--export source format output)
      (list :outputPath output-path))))

;;; Clock table (read-only report, S-045 FR-C1 / T-258) ---------------------
;;
;; `clock/table' renders an org-clocktable over ONE mirror file (scope =
;; path) or the whole mirror (scope = "all") for a time block (today /
;; thisweek) with daily steps.  The result is the ASCII text org itself
;; produces (`org-dblock-write:clocktable' with the standard
;; `org-clocktable-write-default' formatter — the `#+BEGIN: clocktable'
;; dynamic-block machinery, i.e. what `org-clock-report' inserts).  The
;; mirror is only READ: files are visited as scan caches (stale-buffer
;; pattern T-245) and never saved; empty CLOCK data yields org's zero
;; table, not an error.

(defun andromacs-bridge--clocktable-files (scope)
  "Absolute file list of clock/table SCOPE: \"all\" or one mirror path.
Path validation is S-008 (`--file-name'); a missing scope file signals
`andromacs-bridge-invalid-params' (the agenda rule)."
  (if (string= scope "all")
      (mapcar #'andromacs-bridge--file-name (andromacs-bridge--org-files))
    (let ((file (andromacs-bridge--file-name scope)))
      (unless (file-regular-p file)
        (signal 'andromacs-bridge-invalid-params
                (list (format "no such file in mirror: %s" scope))))
      (list file))))

(defconst andromacs-bridge--clock-compact-re
  (concat "^\\([ \t]*CLOCK:[ \t]*\\)"
          "\\(\\[\\([0-9]\\{4\\}\\)-\\([0-9]\\{2\\}\\)-\\([0-9]\\{2\\}\\)"
          " [A-Za-z]\\{3\\} \\([0-9]\\{2\\}\\):\\([0-9]\\{2\\}\\)\\]\\)"
          "--\\([0-9]\\{2\\}\\):\\([0-9]\\{2\\}\\)")
  "Regexp for a legacy compact `CLOCK: [start]--HH:MM' line.
Group 1 is the `CLOCK: ' prefix, 2 the start timestamp, 3-5 its date, 6-7
its time, 8-9 the compact end.  Org's clock scanner accepts only
`[start]--[end]' (or a naked `=> H:MM' duration), so these lines are
expanded before a clocktable report (andromacs wrote same-day closes
compactly before T-276).")

(defun andromacs-bridge--clocktable-expanded-text (file)
  "Return FILE text with legacy compact CLOCK ends expanded, or nil.
Only lines matching `andromacs-bridge--clock-compact-re' change: the compact
end `--HH:MM' becomes org's full `--[YYYY-MM-DD HH:MM]'.  When the end time
is earlier than the start, the end is on the next calendar day (the legacy
compact form was same-day, but be tolerant of hand-edited lines).  The file
itself is only read."
  (with-temp-buffer
    (insert-file-contents file)
    (let ((case-fold-search nil)
          (changed nil))
      (goto-char (point-min))
      (while (re-search-forward andromacs-bridge--clock-compact-re nil t)
        (setq changed t)
        (let* ((prefix (match-string 1))
               (start (match-string 2))
               (year (string-to-number (match-string 3)))
               (month (string-to-number (match-string 4)))
               (day (string-to-number (match-string 5)))
               (start-hour (string-to-number (match-string 6)))
               (start-minute (string-to-number (match-string 7)))
               (end-hour (string-to-number (match-string 8)))
               (end-minute (string-to-number (match-string 9)))
               (next-day (< (+ (* end-hour 60) end-minute)
                             (+ (* start-hour 60) start-minute)))
               (end-time (encode-time 0 end-minute end-hour
                                      (+ day (if next-day 1 0))
                                      month year nil -1 nil)))
          (replace-match
           (concat prefix start "--["
                   (format-time-string "%Y-%m-%d %H:%M" end-time)
                   "]")
           t t)))
      (when changed (buffer-string)))))

(defun andromacs-bridge--clocktable-scan-files (files)
  "Return (SCAN-FILES . TEMP-DIRS) for clock/table over FILES.
A file with legacy compact CLOCK ends is replaced by a temp copy carrying
the org-canonical full end timestamps; the copy keeps the original basename
(the clocktable File column is derived from it).  Files without legacy
lines are used as-is.  The mirror is never written."
  (let ((scan-files nil)
        (temp-dirs nil))
    (dolist (file files)
      (let ((text (andromacs-bridge--clocktable-expanded-text file)))
        (if (null text)
            (push file scan-files)
          (let* ((dir (make-temp-file "andromacs-clocktable-" t))
                 (copy (expand-file-name (file-name-nondirectory file) dir))
                 (coding-system-for-write 'utf-8-unix))
            (with-temp-file copy (insert text))
            (push dir temp-dirs)
            (push copy scan-files)))))
    (cons (nreverse scan-files) (nreverse temp-dirs))))

(defun andromacs-bridge--clocktable (files block step)
  "Render the org-clocktable over FILES for BLOCK with STEP; return the text.
Read-only (S-045 FR-C1.2): org-clock is required lazily, visiting buffers
are dropped when unmodified so the scan re-reads current disk content
(stale-buffer pattern T-245), and the report is built in a temp buffer
through the standard dynamic-block writer — the same code path
`org-clock-report' / `#+BEGIN: clocktable' use, so the text is org's own
\(`org-clocktable-write-default' format).  Legacy compact `--HH:MM' clock
ends (old andromacs files) are expanded in temp copies first — the mirror
itself is never written.  The dynamic-block scaffold (BEGIN/END lines) is
required: `org-clocktable-steps' searches the END marker after each daily
table, and the empty content line keeps the formatter's unterminated last
row off the END line (org-prepare-dblock's `open-line')."
  (andromacs-bridge--org)
  (require 'org-clock)
  ;; org-id must be loaded BEFORE binding `org-id-track-globally' (a defvar
  ;; loading under an active lexical binding of the same name errors; the
  ;; refile/plan precedent T-095).
  (require 'org-id)
  (dolist (file files)
    (let ((buf (get-file-buffer file)))
      (when (and buf (not (buffer-modified-p buf)))
        (kill-buffer buf))))
  (let* ((scan (andromacs-bridge--clocktable-scan-files files))
         (scan-files (car scan))
         (temp-dirs (cdr scan)))
    (unwind-protect
        (with-temp-buffer
          (let ((org-inhibit-startup t)
                (org-startup-folded nil)
                (org-agenda-files nil)
                (org-id-track-globally nil)
                (org-element-cache-persistent nil)
                (create-lockfiles nil)
                ;; Deterministic English day names in the daily-report
                ;; headers, whatever the device locale (ASCII org output).
                (system-time-locale "C")
                (inhibit-message t))
            (org-mode)
            (insert "#+BEGIN: clocktable\n#+END:\n")
            (goto-char (point-min))
            (forward-line 1)
            (open-line 1)
            (org-dblock-write:clocktable
             (list :scope scan-files :block (intern block) :step (intern step)))
            ;; The report is the dynamic-block CONTENT (BEGIN..END).
            (goto-char (point-min))
            (forward-line 1)
            (let ((beg (point)))
              (re-search-forward "^#\\+END:")
              (buffer-substring-no-properties beg (match-beginning 0)))))
      ;; Temp copies are visited by the writer; drop those buffers before
      ;; deleting their directories (the mirror originals stay untouched).
      (dolist (file scan-files)
        (unless (member file files)
          (let ((buf (find-buffer-visiting file)))
            (when buf
              (with-current-buffer buf (set-buffer-modified-p nil))
              (kill-buffer buf)))))
      (dolist (dir temp-dirs)
        (ignore-errors (delete-directory dir t))))))

(defun andromacs-bridge--bounded-table (table)
  "Result plist (:table S :truncated B) cut to the message budget.
The table is ONE string (not an entry list): over-budget text is cut from
the end at a line boundary and `truncated' is set (S-045 FR-C1.3, the
`--bounded' shrink rule).  An over-long answer would be a protocol parse
error on the client."
  (let* ((text table)
         (truncated nil)
         (size (string-bytes
                (json-serialize (list :table text :truncated :false)))))
    (while (and (> size andromacs-bridge-max-response-bytes)
                (> (length text) 0))
      (setq truncated t)
      (setq text (substring text 0 (max 0 (floor (* (length text) 0.9)))))
      ;; Cut at a line boundary so the kept prefix stays readable.
      (let ((nl (string-match "\n[^\n]*\\'" text)))
        (when nl (setq text (substring text 0 nl))))
      (setq size (string-bytes
                  (json-serialize (list :table text :truncated t)))))
    (list :table text :truncated (if truncated t :false))))

(defun andromacs-bridge--handle-clock-table (params)
  "Handle `clock/table': validate scope/block/step, render read-only.
Returns (:table STRING :truncated BOOL).  scope is a mirror path or
\"all\"; block is today/thisweek; step is optional and only `day' (the
default).  A broken scope/block/step is -32602, an unsafe path -32001."
  (let* ((scope (alist-get 'scope params))
         (block (alist-get 'block params))
         (step (andromacs-bridge--nullable (alist-get 'step params))))
    (unless (and (stringp scope) (not (string-empty-p scope)))
      (signal 'andromacs-bridge-invalid-params
              '("scope must be a mirror path or \"all\"")))
    (unless (and (stringp block) (member block '("today" "thisweek")))
      (signal 'andromacs-bridge-invalid-params
              '("block must be today or thisweek")))
    (when (and step (not (equal step "day")))
      (signal 'andromacs-bridge-invalid-params
              '("step must be day (the only v1 step)")))
    (let* ((files (andromacs-bridge--clocktable-files scope))
           (table (andromacs-bridge--clocktable files block (or step "day"))))
      (andromacs-bridge--bounded-table table))))

;;; Handlers -----------------------------------------------------------------

(defun andromacs-bridge--handle-config-set (params)
  "Handle `config/set' (S-054 FR-4, T-299): apply app settings to Org.
v1 accepts one whitelisted key, `tagsExcludeFromInheritance' — the list of
tags that are not inherited by child headlines in an org MATCH scan
\(`org-tags-exclude-from-inheritance').  The value must be an array of valid
org tags (empty is allowed and means \"inherit everything\"); anything else is
-32602.  Idempotent: `setq' of the same list is harmless (retries are fine)."
  (let ((raw (alist-get 'tagsExcludeFromInheritance params)))
    (unless (and raw (or (vectorp raw) (consp raw)))
      (signal 'andromacs-bridge-invalid-params
              '("tagsExcludeFromInheritance must be an array of tags")))
    (let ((tags (append raw nil)))
      (dolist (tag tags)
        (unless (and (stringp tag)
                     (string-match-p "\\`[[:alnum:]_@#%]+\\'" tag))
          (signal 'andromacs-bridge-invalid-params
                  (list (format "invalid tag in tagsExcludeFromInheritance: %S"
                                tag)))))
      ;; `org' must be loaded before the variable is set (it is a defcustom
      ;; of org.el); the scan itself reads the variable, so no re-index.
      (andromacs-bridge--org)
      (setq org-tags-exclude-from-inheritance (append tags nil))
      (list :ok t))))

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
        :verbose (if (eq t (alist-get 'verbose params)) t :false)
        :indexedFiles (hash-table-count andromacs-bridge--index)))

(defun andromacs-bridge--agenda-entry (path headline)
  "Agenda entry for PATH/HEADLINE, or nil when it is not an active TODO."
  (when (andromacs-bridge--active-p headline)
    (list :path path
          :startLine (plist-get headline :line)
          :title (plist-get headline :title)
          :date (or (plist-get headline :date) :null)
          :todo (plist-get headline :todo))))

(defun andromacs-bridge--agenda (query)
  "Build agenda entries from the mirror, optionally filtered by org QUERY.
Empty QUERY means \"all active TODO entries\", like the native agenda; the
headlines then come from the in-memory index (`--cached-headlines', mtime
freshness) instead of a fresh scan (S-042 FR-1, T-245).  A non-empty QUERY
keeps the full `org-map-entries' scan: MATCH semantics belong to org."
  (let ((match (and (stringp query)
                    (not (string-empty-p (string-trim query)))
                    (string-trim query)))
        (entries nil)
        (count 0)
        (truncated nil))
    (dolist (path (andromacs-bridge--org-files))
      (unless truncated
        (dolist (headline (if match
                              (andromacs-bridge--headlines
                               (andromacs-bridge--file-name path) match)
                            (andromacs-bridge--cached-headlines path)))
          (when (and (not truncated) (andromacs-bridge--active-p headline))
            ;; A counter, not `(length entries)': the list grows to the limit,
            ;; so a per-push length walk is O(n^2) (T-245 warm budget).  The
            ;; truncation point and `truncated' semantics are unchanged.
            (if (>= count andromacs-bridge-entry-limit)
                (setq truncated t)
              (push (andromacs-bridge--agenda-entry path headline) entries)
              (setq count (1+ count)))))))
    (let ((result (andromacs-bridge--bounded :entries (nreverse entries))))
      (if truncated (plist-put result :truncated t) result))))

(defun andromacs-bridge--outline-items (path query)
  "Outline items for PATH, filtered by org QUERY (nil = every headline)."
  (let ((match (and (stringp query)
                    (not (string-empty-p (string-trim query)))
                    (string-trim query)))
        (headlines (if (and (stringp query)
                            (not (string-empty-p (string-trim query))))
                       (andromacs-bridge--headlines
                        (andromacs-bridge--file-name path)
                        (string-trim query))
                     (andromacs-bridge--cached-headlines path)))
        (items nil)
        (truncated nil))
    (dolist (headline headlines)
      (when (not truncated)
        (if (>= (length items) andromacs-bridge-entry-limit)
            (setq truncated t)
          (push (list :startLine (plist-get headline :line)
                      :level (plist-get headline :level)
                      :title (plist-get headline :title))
                items))))
    (let ((result (andromacs-bridge--bounded :items (nreverse items))))
      (if truncated (plist-put result :truncated t) result))))

(defun andromacs-bridge--dispatch (id method params)
  "Answer one request: a success result or a JSON-RPC error."
  (condition-case error
      (cond
       ((string= method "agenda/build")
        (andromacs-bridge--result id
                                  (andromacs-bridge--agenda
                                   (alist-get 'query params))))
       ((string= method "file/index")
        (let ((result (andromacs-bridge--index-file
                       (alist-get 'path params)
                       (alist-get 'hash params)
                       (alist-get 'revision params))))
          (andromacs-bridge--result
           id (list :indexed (length (plist-get result :headlines))
                    :elapsedMs (plist-get result :elapsed-ms)))))
       ((string= method "file/changed")
        ;; The mirror is already updated by the app; re-reading it is the only
        ;; way to stay current without sending contents (ADR-0006).
        (andromacs-bridge--index-file (alist-get 'path params)
                                      nil (alist-get 'revision params))
        (andromacs-bridge--result id (list :ok t)))
       ((string= method "outline/query")
        (let ((result (andromacs-bridge--outline-items
                       (alist-get 'path params)
                       (alist-get 'query params))))
          (andromacs-bridge--result
           id (list :items (plist-get result :items)
                    :truncated (plist-get result :truncated)))))
       ((string= method "capture/render")
        (andromacs-bridge--result
         id (andromacs-bridge--handle-capture-render params)))
       ((string= method "refile/plan")
        (andromacs-bridge--result
         id (andromacs-bridge--handle-refile-plan params)))
       ((string= method "export/run")
        (andromacs-bridge--result
         id (andromacs-bridge--handle-export-run params)))
       ((string= method "clock/table")
        (andromacs-bridge--result
         id (andromacs-bridge--handle-clock-table params)))
       ((string= method "config/set")
        (andromacs-bridge--result
         id (andromacs-bridge--handle-config-set params)))
       (t (signal 'andromacs-bridge-unsupported (list method))))
    (andromacs-bridge-unsupported
     (andromacs-bridge--error id -32601
                              (format "method not supported: %s"
                                      (car (cdr error)))))
    (andromacs-bridge-invalid-path
     (andromacs-bridge--error id -32001 (format "%s" (car (cdr error)))))
    (andromacs-bridge-invalid-params
     (andromacs-bridge--error id -32602 (format "%s" (car (cdr error)))
                              (nth 2 error)))
    (andromacs-bridge-conflict
     (andromacs-bridge--error id -32604 (format "%s" (car (cdr error)))))
    (error
     (andromacs-bridge--error id -32603 (error-message-string error)))))

(defun andromacs-bridge--parse (line)
  "Parse LINE into an alist; return the symbol `parse-error' on failure."
  (condition-case err
      (json-parse-string line :object-type 'alist
                              :array-type 'array
                              :null-object :null
                              :false-object :false)
    (error
     (andromacs-bridge--error :null -32700
                              (format "parse error: %s"
                                      (error-message-string err)))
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
          (andromacs-bridge--dispatch id method params)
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

(andromacs-bridge--prepare-temp-directory)

(when andromacs-bridge-autostart
  (andromacs-bridge--serve))
