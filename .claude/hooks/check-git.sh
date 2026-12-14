#!/usr/bin/env bash
# PreToolUse hook for Bash: checks a `git commit` message and a `git push` against the git rules
# of CLAUDE.md ("Git workflow"). Exit 2 blocks the command and shows the message to Claude.
# The commit check runs before the commit exists, because `--amend` is denied and pushed commits
# are never rewritten; the push check stays as the final gate.
set -uo pipefail

input=$(cat)
command=$(printf '%s' "$input" | jq -r '.tool_input.command // empty' 2>/dev/null)
[ -z "$command" ] && exit 0

subject_re='^(feat|fix|perf|refactor|test|docs|build|ci|chore)(\([a-z0-9-]+\))?!?: [a-z0-9`].*[^.]$'
signoff='Signed-off-by: YamTee <thalha.moha@gmail.com>'
ai_re='Generated (with|by) Claude|Co-Authored-By:.*(Claude|anthropic)|Claude-Session:|claude\.ai/code|@anthropic\.com|🤖'

# `git commit` (optionally `git -C <dir> commit`) with a message given by -m/--message or -F/--file.
commit_re='(^|[^[:alnum:]_./-])git([[:space:]]+-C[[:space:]]+[^[:space:]]+)?[[:space:]]+commit([[:space:]]|$)'
if [[ $command =~ $commit_re ]]; then
  rest=${command#*"${BASH_REMATCH[0]}"}
  dir=$(printf '%s' "$command" | sed -nE 's/.*git[[:space:]]+-C[[:space:]]+([^[:space:]]+)[[:space:]]+commit.*/\1/p')
  dir=${dir:-${CLAUDE_PROJECT_DIR:-.}}
  message="" subject="" known=1
  msg_opt_re='(^|[[:space:]])(-[A-Za-z]*m|--message)(=|[[:space:]]+)'
  file_opt_re='(^|[[:space:]])(-[A-Za-z]*F|--file)(=|[[:space:]]+)'
  if [[ $rest =~ $msg_opt_re ]]; then
    arg=${rest#*"${BASH_REMATCH[0]}"}
    message=$arg
    if [[ $arg =~ ^\"\$\(cat[[:space:]]+\<\< ]]; then
      # -m "$(cat <<'EOF' ... EOF)": the subject is the first line of the here-document.
      body=${arg#*$'\n'}
      subject=${body%%$'\n'*}
    elif [[ $arg == \"* ]]; then
      line=${arg:1}
      line=${line%%$'\n'*}
      line=${line//\\\\/$'\x02'}
      line=${line//\\\"/$'\x01'}
      line=${line%%\"*}
      line=${line//$'\x01'/\"}
      line=${line//\\\`/\`}
      line=${line//\\\$/$'\x03'}
      [[ $line == *'$'* || $line == *'`'* ]] && known=0
      line=${line//$'\x03'/\$}
      subject=${line//$'\x02'/\\}
    elif [[ $arg == \'* ]]; then
      line=${arg:1}
      line=${line%%$'\n'*}
      subject=${line%%\'*}
    else
      subject=${arg%%[[:space:];&|]*}
      [[ $subject == *'$'* ]] && known=0
    fi
  elif [[ $rest =~ $file_opt_re ]]; then
    file=${rest#*"${BASH_REMATCH[0]}"}
    file=${file%%[[:space:];&|]*}
    file=${file#[\"\']}
    file=${file%[\"\']}
    [[ $file != /* ]] && file="$dir/$file"
    if [ -f "$file" ]; then
      message=$(cat "$file")
      subject=${message%%$'\n'*}
    else
      known=0
    fi
  fi

  if [ -n "$message" ]; then
    problems=()
    if [ "$known" = 1 ] && [ -n "$subject" ]; then
      if ! printf '%s' "$subject" | grep -Eq "$subject_re"; then
        problems+=("The subject is not <type>(<scope>): <lowercase imperative subject without a period>: \"$subject\"")
      fi
      if [ "${#subject}" -gt 72 ]; then
        problems+=("The subject is ${#subject} characters; at most 72: \"$subject\"")
      fi
    fi
    if ! printf '%s\n' "$rest" | grep -Eq '(^|[[:space:]])(-[A-Za-z]*s[A-Za-z]*|--signoff)([[:space:]]|$)' &&
      ! printf '%s\n' "$message" | grep -Fq "$signoff"; then
      problems+=("Commit with -s so the message ends with \"$signoff\".")
    fi
    if printf '%s\n' "$message" | grep -Eiq "$ai_re"; then
      problems+=("The message mentions an AI tool as author or attribution. Remove that line.")
    fi
    if [ "${#problems[@]}" -gt 0 ]; then
      {
        echo "Commit blocked by .claude/hooks/check-git.sh (CLAUDE.md, \"Git workflow\"):"
        for p in "${problems[@]}"; do echo "- $p"; done
        echo "Nothing was committed. Run the commit again with a fixed message."
      } >&2
      exit 2
    fi
  fi
fi

# Only `git push` (optionally `git -C <dir> push`) is checked below.
if ! printf '%s' "$command" |
  grep -Eq '(^|[^[:alnum:]_./-])git([[:space:]]+-C[[:space:]]+[^[:space:]]+)?[[:space:]]+push([[:space:]]|$)'; then
  exit 0
fi

problems=()
block() { problems+=("$1"); }

if printf '%s' "$command" | grep -Eq '(^|[[:space:]])(--force|--force-with-lease|-f)([[:space:]=]|$)'; then
  block "Force pushes are never allowed. Merge origin/main instead of rewriting history."
fi
if printf '%s' "$command" | grep -Eq -- '--no-verify'; then
  block "--no-verify is never allowed."
fi
if printf '%s' "$command" | grep -Eq '(^|[[:space:]:])(refs/heads/)?(main|master)([[:space:]]|$)'; then
  block "Never push to main. Push your own branch and open a pull request."
fi

dir=$(printf '%s' "$command" | sed -nE 's/.*git[[:space:]]+-C[[:space:]]+([^[:space:]]+).*/\1/p')
dir=${dir:-${CLAUDE_PROJECT_DIR:-.}}
branch=$(git -C "$dir" rev-parse --abbrev-ref HEAD 2>/dev/null || echo "")

if [ "$branch" = "main" ] || [ "$branch" = "master" ]; then
  block "You are on $branch. Start a branch from fresh origin/main: git switch -c <type>/<scope>-<description> origin/main"
elif [ "$branch" = "HEAD" ]; then
  block "HEAD is detached. Switch to a named branch before pushing."
elif [ -n "$branch" ]; then
  name_re='^((feat|fix|perf|refactor|test|docs|build|ci|chore)/[a-z0-9]+(-[a-z0-9]+)+|hotfix/[0-9]+\.[0-9]+\.[0-9]+)$'
  if ! printf '%s' "$branch" | grep -Eq "$name_re" || [ "${#branch}" -gt 50 ]; then
    block "Branch '$branch' does not follow <type>/<scope>-<short-kebab-description> (lowercase, hyphens, at most 50 characters; types: feat fix perf refactor test docs build ci chore). Rename it: git branch -m <new-name>"
  fi
fi

base=""
for ref in origin/main main; do
  if git -C "$dir" rev-parse --verify --quiet "$ref" >/dev/null; then base=$ref; break; fi
done

if [ -n "$base" ] && [ -n "$branch" ] && [ "$branch" != "HEAD" ]; then
  while IFS= read -r sha; do
    [ -z "$sha" ] && continue
    subject=$(git -C "$dir" log -1 --format=%s "$sha")
    body=$(git -C "$dir" log -1 --format=%B "$sha")
    author=$(git -C "$dir" log -1 --format='%an <%ae>' "$sha")
    short=${sha:0:9}
    if ! printf '%s' "$subject" | grep -Eq "$subject_re"; then
      block "Commit $short subject is not <type>(<scope>): <lowercase imperative subject without a period>: \"$subject\""
    fi
    if [ "${#subject}" -gt 72 ]; then
      block "Commit $short subject is ${#subject} characters; at most 72."
    fi
    if ! printf '%s\n' "$body" | grep -Fxq "$signoff"; then
      block "Commit $short has no sign-off line \"$signoff\". Set the identity (git config user.name/user.email) and commit with -s."
    fi
    if printf '%s\n%s\n' "$body" "$author" | grep -Eiq "$ai_re"; then
      block "Commit $short mentions an AI tool as author or attribution. Remove that line."
    fi
  done < <(git -C "$dir" rev-list --no-merges "$base..HEAD" 2>/dev/null)
fi

if [ "${#problems[@]}" -gt 0 ]; then
  {
    echo "Push blocked by .claude/hooks/check-git.sh (CLAUDE.md, \"Git workflow\"):"
    for p in "${problems[@]}"; do echo "- $p"; done
    echo "Fix these with new commits or a renamed branch; never rewrite pushed history."
  } >&2
  exit 2
fi
exit 0
