#!/usr/bin/env bash
set -euo pipefail

finish() {
    local status=$?
    trap - EXIT
    if [[ -t 0 && -t 1 ]]; then
        if [[ "$status" -eq 0 ]]; then
            read -r -p "Скрипт завершён. Нажми Enter, чтобы закрыть окно..." _
        else
            read -r -p "Скрипт завершился с ошибкой (код $status). Нажми Enter..." _
        fi
    fi
    exit "$status"
}
trap finish EXIT

script_dir="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
repo_root="$(git -C "$script_dir/.." rev-parse --show-toplevel)"
cd "$repo_root"

if [[ $# -ne 0 ]]; then
    echo "Usage: ./scripts/release.sh" >&2
    exit 2
fi

read -r -p "Какую версию выпустить? (например, 0.1.2): " version
version="${version#v}"
if [[ ! "$version" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]]; then
    echo "Укажи версию в формате MAJOR.MINOR.PATCH, например 0.1.2." >&2
    exit 2
fi

read -r -p "Напиши понятное сообщение коммита: " commit_message
if [[ -z "${commit_message//[[:space:]]/}" ]]; then
    echo "Сообщение коммита не может быть пустым." >&2
    exit 2
fi

tag="v$version"
release_branch="release/$version"
gradle_file="app/build.gradle.kts"
release_paths=(
    .github
    .gitignore
    Logo
    README.md
    RELEASE_SETUP.md
    app/build.gradle.kts
    app/src
    build.gradle.kts
    docs
    gradle
    gradle.properties
    gradlew
    gradlew.bat
    icons
    scripts
    settings.gradle.kts
)

if [[ "$(git branch --show-current)" != "main" ]]; then
    echo "Запусти скрипт из ветки main." >&2
    exit 1
fi

remote_url="$(git remote get-url --push origin)"
case "$remote_url" in
    git@*|ssh://*) ;;
    *)
        echo "Remote origin использует не SSH: $remote_url" >&2
        echo "Настрой SSH URL, например git@github.com:Vlaaaac/Lessononly.git." >&2
        exit 1
        ;;
esac

if ! command -v gh >/dev/null 2>&1; then
    echo "Для создания PR установи GitHub CLI (gh)." >&2
    exit 1
fi
if ! gh auth status --hostname github.com >/dev/null 2>&1; then
    echo "Сначала авторизуйся в GitHub CLI: gh auth login --hostname github.com --git-protocol ssh" >&2
    exit 1
fi

git fetch origin
if [[ "$(git rev-parse HEAD)" != "$(git rev-parse origin/main)" ]]; then
    echo "Локальная main не совпадает с origin/main. Обнови ветку и повтори запуск." >&2
    exit 1
fi

if git show-ref --verify --quiet "refs/tags/$tag"; then
    echo "Тег $tag уже существует локально." >&2
    exit 1
fi

remote_tag="$(git ls-remote --tags origin "refs/tags/$tag" "refs/tags/$tag^{}")"
if [[ -n "$remote_tag" ]]; then
    echo "Тег $tag уже существует на GitHub." >&2
    exit 1
fi

remote_branch="$(git ls-remote --heads origin "$release_branch")"
if git show-ref --verify --quiet "refs/heads/$release_branch" || [[ -n "$remote_branch" ]]; then
    echo "Ветка $release_branch уже существует. Проверь незавершённый PR." >&2
    exit 1
fi

version_code="$(sed -nE 's/^[[:space:]]*versionCode = ([0-9]+)[[:space:]]*$/\1/p' "$gradle_file")"
if [[ ! "$version_code" =~ ^[0-9]+$ ]]; then
    echo "Не удалось прочитать единственный versionCode из $gradle_file." >&2
    exit 1
fi

version_name_count="$(grep -Ec '^[[:space:]]*versionName = "[^"]*"[[:space:]]*$' "$gradle_file")"
if [[ "$version_name_count" -ne 1 ]]; then
    echo "В $gradle_file должна быть ровно одна строка versionName." >&2
    exit 1
fi

next_version_code=$((10#$version_code + 1))
printf 'Тег: %s; versionCode: %s -> %s\n' "$tag" "$version_code" "$next_version_code"
echo "Будут добавлены изменения в исходниках и настройках:"
git status --short -- "${release_paths[@]}"
if [[ -n "$(git status --short -- .gradle build app/build app/release)" ]]; then
    echo "Изменения сборки (.gradle, build, app/build, app/release) будут исключены."
fi

read -r -p "Продолжить: add, commit, push и релиз? [Y/n] " answer
if [[ "$answer" == "n" || "$answer" == "N" ]]; then
    echo "Релиз отменён."
    exit 0
fi

sed -i -E \
    -e "s/^([[:space:]]*versionCode = )[0-9]+[[:space:]]*$/\1${next_version_code}/" \
    -e "s/^([[:space:]]*versionName = \").*(\")[[:space:]]*$/\1Beta ${version}\2/" \
    "$gradle_file"

git add -A -- "${release_paths[@]}"
echo "Список файлов коммита:"
git diff --cached --name-status -- "${release_paths[@]}"
git switch -c "$release_branch"
git commit --only -m "$commit_message" -- "${release_paths[@]}"
git push --quiet --set-upstream origin "$release_branch"

pr_url="$(gh pr create \
    --base main \
    --head "$release_branch" \
    --title "$commit_message" \
    --body "Релиз $tag. После успешной проверки CI слей этот PR, чтобы скрипт опубликовал релиз.")"
printf 'PR создан: %s\n' "$pr_url"
echo "Ожидаю слияния PR после успешного CI. Не закрывай это окно."

while true; do
    pr_state="$(gh pr view "$pr_url" --json state,mergedAt --jq \
        'if .mergedAt != null then "MERGED" else .state end')"
    case "$pr_state" in
        MERGED)
            break
            ;;
        CLOSED)
            echo "PR закрыт без слияния; тег не создан." >&2
            exit 1
            ;;
        OPEN)
            sleep 15
            ;;
        *)
            echo "Неожиданный статус PR: $pr_state" >&2
            exit 1
            ;;
    esac
done

git fetch origin main
git switch main
git pull --ff-only origin main
git tag -a "$tag" -m "Release $tag"
git push origin "$tag"

printf 'Тег %s отправлен по SSH. GitHub Actions собирает и публикует APK.\n' "$tag"
