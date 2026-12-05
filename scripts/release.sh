#!/usr/bin/env bash
set -euo pipefail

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

tag="v$version"
gradle_file="app/build.gradle.kts"

if [[ "$(git branch --show-current)" != "main" ]]; then
    echo "Запусти скрипт из ветки main." >&2
    exit 1
fi

if ! git diff --quiet HEAD -- \
    app/src .github app/build.gradle.kts build.gradle.kts settings.gradle.kts \
    gradle gradle.properties RELEASE_SETUP.md scripts; then
    echo "Сначала закоммить изменения приложения и workflow." >&2
    exit 1
fi

untracked_files="$(git ls-files --others --exclude-standard)"
if [[ -n "$untracked_files" ]]; then
    echo "Сначала добавь в Git или игнорируй неотслеживаемые файлы:" >&2
    printf '%s\n' "$untracked_files" >&2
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
printf 'Release %s: versionCode %s -> %s\n' "$tag" "$version_code" "$next_version_code"
read -r -p "Подтвердить коммит, push в main и отправку тега? [y/N] " answer
if [[ "$answer" != "y" && "$answer" != "Y" ]]; then
    echo "Release cancelled."
    exit 0
fi

sed -i -E \
    -e "s/^([[:space:]]*versionCode = )[0-9]+[[:space:]]*$/\1${next_version_code}/" \
    -e "s/^([[:space:]]*versionName = \").*(\")[[:space:]]*$/\1Beta ${version}\2/" \
    "$gradle_file"

git add -- "$gradle_file"
git commit --only -m "Release $tag" -- "$gradle_file"
git push origin main
git tag -a "$tag" -m "Release $tag"
git push origin "$tag"

printf 'Release workflow started for %s.\n' "$tag"
printf 'Check: https://github.com/Vlaaaaclav/Lessononly/actions\n'
