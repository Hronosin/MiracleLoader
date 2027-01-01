//! Messages in English and Russian. Every text the installer shows, the GUI's and the headless
//! mode's, comes from here, so both speak the same words.

use std::fmt;

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Lang {
    En,
    Ru,
}

impl Lang {
    /// The system's language: Russian for ru (and uk, be, kk, whose users read Russian more often
    /// than English), English otherwise. `MIRACLE_LANG=ru|en` overrides it.
    pub fn system() -> Lang {
        if let Ok(l) = std::env::var("MIRACLE_LANG") {
            return Lang::from_tag(&l).unwrap_or(Lang::En);
        }
        Lang::from_tag(&system_tag()).unwrap_or(Lang::En)
    }

    /// `ru`, `ru_RU.UTF-8`, `ru-RU`, `uk`... to a language; `None` for an empty tag.
    pub fn from_tag(tag: &str) -> Option<Lang> {
        let t = tag.trim().to_ascii_lowercase();
        if t.is_empty() {
            return None;
        }
        let primary: String = t.chars().take_while(|c| c.is_ascii_alphabetic()).collect();
        Some(match primary.as_str() {
            "ru" | "uk" | "be" | "kk" => Lang::Ru,
            _ => Lang::En,
        })
    }
}

#[cfg(windows)]
fn system_tag() -> String {
    // LANGID: the low 10 bits are the primary language. 0x19 Russian, 0x22 Ukrainian, 0x23 Belarusian, 0x3f Kazakh.
    let id = unsafe { windows_sys::Win32::Globalization::GetUserDefaultUILanguage() } & 0x3ff;
    match id {
        0x19 => "ru",
        0x22 => "uk",
        0x23 => "be",
        0x3f => "kk",
        _ => "en",
    }
    .to_string()
}

#[cfg(not(windows))]
fn system_tag() -> String {
    for v in ["LC_ALL", "LC_MESSAGES", "LANG", "LANGUAGE"] {
        if let Ok(s) = std::env::var(v) {
            if !s.is_empty() && s != "C" && s != "POSIX" {
                return s;
            }
        }
    }
    String::new()
}

/// A message: a key into the table and its arguments ({0}, {1}...).
#[derive(Clone, Debug, PartialEq, Eq)]
pub struct Msg {
    pub key: &'static str,
    pub args: Vec<String>,
}

impl Msg {
    pub fn new(key: &'static str, args: &[&dyn fmt::Display]) -> Msg {
        Msg { key, args: args.iter().map(|a| a.to_string()).collect() }
    }

    pub fn text(&self, lang: Lang) -> String {
        let mut s = tr(lang, self.key);
        for (i, a) in self.args.iter().enumerate() {
            s = s.replace(&format!("{{{i}}}"), a);
        }
        s
    }
}

impl fmt::Display for Msg {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        f.write_str(&self.text(Lang::En))
    }
}

/// `msg!("key", a, b)`: a [`Msg`] with arguments.
#[macro_export]
macro_rules! msg {
    ($key:expr) => { $crate::i18n::Msg::new($key, &[]) };
    ($key:expr, $($a:expr),+ $(,)?) => { $crate::i18n::Msg::new($key, &[$(&$a),+]) };
}

/// The text of a key; the key itself when it has none (a missing text shows, instead of hiding).
pub fn tr(lang: Lang, key: &str) -> String {
    match TABLE.iter().find(|(k, _, _)| *k == key) {
        Some((_, en, ru)) => (if lang == Lang::Ru { ru } else { en }).to_string(),
        None => key.to_string(),
    }
}

/// (key, English, Russian).
pub static TABLE: &[(&str, &str, &str)] = &[
    // --- the window ---
    ("title", "Sacerdos Miraculi {0}: MiracleLoader's hub", "Sacerdos Miraculi {0}: центр MiracleLoader"),
    ("lang", "Language", "Язык"),
    ("step.launcher", "1. Launcher", "1. Лаунчер"),
    ("step.instance", "2. Instance", "2. Сборка (инстанс)"),
    ("step.version", "2. Minecraft version", "2. Версия Minecraft"),
    ("step.options", "3. Extras", "3. Дополнительно"),
    (
        "launcher.none",
        "No launcher was found. Pick its folder with \"Browse...\".",
        "Лаунчер не найден. Укажите его папку кнопкой «Обзор...».",
    ),
    ("launcher.browse", "Browse...", "Обзор..."),
    (
        "launcher.browse.title",
        "The launcher's folder (Prism Launcher, MultiMC or .minecraft)",
        "Папка лаунчера (Prism Launcher, MultiMC или .minecraft)",
    ),
    (
        "launcher.browse.bad",
        "{0} isn't a Prism Launcher, MultiMC or .minecraft folder.",
        "{0} не похожа на папку Prism Launcher, MultiMC или .minecraft.",
    ),
    ("kind.prism", "Prism Launcher", "Prism Launcher"),
    ("kind.multimc", "MultiMC", "MultiMC"),
    ("kind.official", "Minecraft Launcher (.minecraft)", "Minecraft Launcher (.minecraft)"),
    ("kind.flatpak", "Flatpak", "Flatpak"),
    (
        "official.note",
        "Also for launchers that read .minecraft/versions, like TLauncher.",
        "Подходит и для лаунчеров, которые читают .minecraft/versions, например TLauncher.",
    ),
    ("instance.new", "Create a new instance", "Создать новую сборку"),
    ("instance.name", "Name", "Название"),
    ("instance.version", "Minecraft", "Minecraft"),
    ("instance.installed", "MiracleLoader {0}", "MiracleLoader {0}"),
    ("instance.other", "has {0}", "уже с {0}"),
    ("instance.none", "No instances yet: create a new one.", "Сборок пока нет: создайте новую."),
    (
        "version.unsupported",
        "MiracleLoader runs mods on 26.x and 1.21.11; on {0} only mods baked for it will load.",
        "MiracleLoader запускает моды на 26.x и 1.21.11; на {0} загрузятся только моды, собранные под неё.",
    ),
    (
        "opt.toolchain",
        "MiracleToolChain library (most Miracle mods need it)",
        "Библиотека MiracleToolChain (она нужна большинству модов для Miracle)",
    ),
    (
        "opt.horizon",
        "Event Horizon Extension (mods that use it say so)",
        "Event Horizon Extension (моды, которым он нужен, пишут об этом)",
    ),
    (
        "opt.fabric",
        "Fabric mods: OPWGB and Miracle Embroidery (Fabric API)",
        "Моды для Fabric: OPWGB и Miracle Embroidery (Fabric API)",
    ),
    ("opt.java", "Java 25: {0}", "Java 25: {0}"),
    ("java.launcher", "the launcher brings its own", "лаунчер приносит свою"),
    ("java.found", "found, {0}", "найдена, {0}"),
    (
        "java.download",
        "none found: Eclipse Temurin 25 will be downloaded (about 50 MB)",
        "не найдена: будет скачана Eclipse Temurin 25 (около 50 МБ)",
    ),
    ("java.instance", "the instance's own, {0}", "своя у сборки, {0}"),
    ("btn.install", "Install", "Установить"),
    ("btn.uninstall", "Uninstall", "Удалить"),
    ("btn.refresh", "Refresh", "Обновить"),
    ("btn.folder", "Open folder", "Открыть папку"),
    (
        "done.install",
        "Done. Start the launcher, pick \"{0}\" and play: the log shows [Miracle] lines.",
        "Готово. Запустите лаунчер, выберите «{0}» и играйте: в логе появятся строки [Miracle].",
    ),
    (
        "done.uninstall",
        "MiracleLoader was removed from \"{0}\". The mods folder was left as it was.",
        "MiracleLoader удалён из «{0}». Папка модов осталась как была.",
    ),
    ("done.nothing", "\"{0}\" had no MiracleLoader.", "В «{0}» MiracleLoader не было."),
    ("busy", "Working...", "Выполняется..."),
    // --- a received instance ---
    (
        "r.command",
        "{2} runs \"{0}\", but this system has no {1}: the launcher won't start the game",
        "{2} запускает «{0}», но {1} в этой системе нет: лаунчер не запустит игру",
    ),
    ("r.java", "The instance's Java isn't here: {0}", "Java сборки здесь нет: {0}"),
    ("r.javaarg", "-Dmiracle.java points where there's no Java: {0}", "-Dmiracle.java указывает туда, где Java нет: {0}"),
    ("r.fix.command", "Taking {0} out: {1}", "Убираю {0}: {1}"),
    ("r.fix.java", "Java: the launcher's choice instead of {0}", "Java: на выбор лаунчера вместо {0}"),
    (
        "r.fix.javaarg",
        "Taking -Dmiracle.java={0} out of the JVM arguments",
        "Убираю -Dmiracle.java={0} из аргументов JVM",
    ),
    ("r.none", "\"{0}\": nothing to fix, it will start here.", "«{0}»: чинить нечего, здесь запустится."),
    (
        "r.found",
        "\"{0}\" came from another machine and won't start here as it is:",
        "«{0}» пришла с другого компьютера и здесь как есть не запустится:",
    ),
    ("r.done", "Fixed \"{0}\": it will start here.", "«{0}» исправлена: здесь запустится."),
    ("r.sharing", "Packing \"{0}\" into {1}", "Упаковываю «{0}» в {1}"),
    (
        "r.shared",
        "{0}: {1} files. Send it; your friend adds it in Prism or MultiMC with Add Instance, Import.",
        "{0}: файлов {1}. Отправьте; друг добавит его в Prism или MultiMC через «Добавить экземпляр», «Импорт».",
    ),
    ("r.inside", "{0} is inside the instance: save it elsewhere", "{0} внутри самой сборки: сохраните в другое место"),
    ("r.importing", "Importing {0} into {1}", "Импортирую {0} в {1}"),
    ("r.badzip", "{0} isn't a shared instance: {1}", "{0} — не сборка для импорта: {1}"),
    ("r.imported", "\"{0}\" is in the launcher now.", "«{0}» теперь в лаунчере."),
    // --- releases and updates ---
    ("s.release", "Getting MiracleLoader {0} from GitHub", "Беру MiracleLoader {0} с GitHub"),
    ("s.update", "Updating \"{0}\" from {1} to {2}", "Обновляю «{0}» с {1} до {2}"),
    ("e.nosums", "The release {0} has no SHA256SUMS: not installed", "У релиза {0} нет SHA256SUMS: не ставлю"),
    ("e.notinsums", "{0} isn't in the SHA256SUMS of {1}: not installed", "{0} нет в SHA256SUMS релиза {1}: не ставлю"),
    ("e.noasset", "The release {1} has no {0}", "В релизе {1} нет {0}"),
    ("e.norelease", "No release {0} (from {1} on, with SHA256SUMS): {2}", "Нет релиза {0} (начиная с {1}, с SHA256SUMS): {2}"),
    ("done.update", "Updated: {0}.", "Обновлено: {0}."),
    ("done.uptodate", "Everything is up to date ({0}).", "Всё свежее ({0})."),
    // --- Sacerdos Miraculi's tabs (1.54) ---
    ("tab.install", "Install", "Установка"),
    ("tab.instances", "Instances", "Сборки"),
    ("tab.about", "About", "О программе"),
    ("step.installed", "Where MiracleLoader is", "Где стоит MiracleLoader"),
    ("installed.none", "MiracleLoader isn't in this launcher yet.", "В этом лаунчере MiracleLoader пока нет."),
    ("btn.update", "Update {0} to {1}", "Обновить ({0}) до {1}"),
    ("step.import", "An instance from a friend", "Сборка от друга"),
    (
        "import.hint",
        "A zip made with \"Pack for a friend\" (or Prism's export): it goes into this launcher, and what won't work here is fixed. Or drop the zip on this window.",
        "Zip, сделанный «Упаковать для друга» (или экспортом Prism): он ляжет в этот лаунчер, а то, что здесь не заработает, исправится. Или просто перетащите zip в это окно.",
    ),
    ("btn.import", "Import a zip...", "Импортировать zip..."),
    ("import.title", "An instance to import", "Сборка для импорта"),
    ("opt.version", "MiracleLoader version:", "Версия MiracleLoader:"),
    ("version.inside", "{0} (inside this program)", "{0} (встроенная)"),
    ("btn.versions", "Other versions...", "Другие версии..."),
    (
        "version.download",
        "{0} is downloaded from GitHub and checked against its SHA256SUMS before anything is installed.",
        "{0} скачается с GitHub и сверится с её SHA256SUMS, прежде чем что-то установится.",
    ),
    (
        "about.what",
        "Installs MiracleLoader into Prism Launcher, MultiMC and the official launcher, updates it, fixes instances that came from another machine and packs yours for a friend.",
        "Ставит MiracleLoader в Prism Launcher, MultiMC и официальный лаунчер, обновляет его, чинит сборки с чужих компьютеров и упаковывает ваши для друзей.",
    ),
    (
        "about.name",
        "Sacerdos Miraculi is Latin for \"the priest of the miracle\": the one who consecrates (the installing is miracle consecrate), hears confessions and drives out what doesn't belong. Miracle Hub, if you'd rather.",
        "Sacerdos Miraculi по-латыни «священник чуда»: тот, кто освящает (установка — это miracle consecrate), исповедует и изгоняет лишнее. Или просто Miracle Hub.",
    ),
    ("about.version", "Version", "Версия"),
    ("about.commit", "Commit", "Коммит"),
    ("about.releases", "Releases", "Релизы"),
    ("step.updates", "Updates", "Обновления"),
    ("btn.check", "Check for updates", "Проверить обновления"),
    ("about.newer", "MiracleLoader {0} is out.", "Вышла MiracleLoader {0}."),
    ("about.page", "The release page of {0}", "Страница релиза {0}"),
    ("about.latest", "This is the newest version.", "Это самая новая версия."),
    (
        "about.network",
        "Asks GitHub only when you press it (and for other versions). Nothing else is sent anywhere.",
        "GitHub спрашивается, только когда вы нажмёте (и для других версий). Больше никуда ничего не отправляется.",
    ),
    ("btn.repair", "Fix", "Исправить"),
    ("btn.share", "Pack for a friend...", "Упаковать для друга..."),
    ("share.title", "Save the instance for a friend", "Сохранить сборку для друга"),
    // --- steps ---
    ("s.check", "Checking {0}", "Проверяю {0}"),
    ("s.create", "Creating the instance \"{0}\" (Minecraft {1})", "Создаю сборку «{0}» (Minecraft {1})"),
    ("s.loader", "Putting the loader in place: {0}", "Кладу загрузчик: {0}"),
    ("s.component", "Adding the MiracleLoader component", "Добавляю компонент MiracleLoader"),
    ("s.mod", "Copying {0} to the mods folder", "Копирую {0} в папку модов"),
    ("s.version", "Writing the version {0}", "Записываю версию {0}"),
    ("s.profile", "Adding the profile \"{0}\"", "Добавляю профиль «{0}»"),
    ("s.java.keep", "Java: {0}", "Java: {0}"),
    ("s.java.set", "Java for the instance: {0}", "Java для сборки: {0}"),
    (
        "s.java.arg",
        "Java 25 for MiracleLoader (the game itself starts on {1}): {0}",
        "Java 25 для MiracleLoader (сама игра стартует на {1}): {0}",
    ),
    ("s.java.search", "Looking for Java 25", "Ищу Java 25"),
    ("s.java.download", "Downloading {0}", "Скачиваю {0}"),
    ("s.java.verify", "Checking the download's SHA-256", "Проверяю SHA-256 загрузки"),
    ("s.java.unpack", "Unpacking Java to {0}", "Распаковываю Java в {0}"),
    ("s.remove", "Removing {0}", "Удаляю {0}"),
    ("s.restore", "Restoring {0}", "Восстанавливаю {0}"),
    (
        "s.old",
        "Minecraft {0} is older than {1}: MiracleToolChain and the other libraries can't run there, so they weren't copied.",
        "Minecraft {0} старше {1}: MiracleToolChain и другие библиотеки там не работают, поэтому не скопированы.",
    ),
    (
        "s.skip",
        "{0} runs on Minecraft {1} and newer, so it wasn't copied for {2}.",
        "{0} работает на Minecraft {1} и новее, поэтому для {2} не скопирован.",
    ),
    (
        "s.obf",
        "Minecraft {0} is obfuscated: mods need a variant baked for exactly {0}.",
        "Minecraft {0} обфусцирован: моды должны быть собраны именно под {0}.",
    ),
    // --- errors ---
    ("e.io", "{0}: {1}", "{0}: {1}"),
    ("e.json", "{0} isn't valid JSON: {1}", "{0} — испорченный JSON: {1}"),
    (
        "e.running",
        "{0} is running ({1}). Close it first: it rewrites the instance's files on exit and would undo the installation.",
        "{0} запущен ({1}). Сначала закройте его: при выходе он перезаписывает файлы сборки и отменит установку.",
    ),
    (
        "e.loader",
        "\"{0}\" already has {1}. Two loaders both want to own the main class: use a clean vanilla instance.",
        "В «{0}» уже есть {1}. Два загрузчика не уживутся в одной сборке: возьмите чистую ванильную сборку.",
    ),
    ("e.noinstance", "No instance called \"{0}\".", "Нет сборки с названием «{0}»."),
    (
        "e.ambiguous",
        "\"{0}\" is the name of {1} instances; use the folder name.",
        "«{0}» — название сразу {1} сборок; укажите имя папки.",
    ),
    ("e.exists", "An instance folder \"{0}\" already exists.", "Папка сборки «{0}» уже есть."),
    ("e.badname", "The instance needs a name.", "У сборки должно быть название."),
    (
        "e.version",
        "Minecraft {0} isn't one MiracleLoader supports here ({1}).",
        "Minecraft {0} здесь не поддерживается (поддерживаются: {1}).",
    ),
    ("e.nolauncher", "No {0} was found. Looked in: {1}", "{0} не найден. Искал в: {1}"),
    ("e.download", "Downloading {0} failed: {1}", "Не удалось скачать {0}: {1}"),
    (
        "e.checksum",
        "{0}: the SHA-256 doesn't match ({1} expected, {2} got). Nothing was installed from it.",
        "{0}: SHA-256 не совпадает (ожидался {1}, получен {2}). Ничего из него не установлено.",
    ),
    ("e.nojava", "No Java 25 in {0}.", "В {0} нет Java 25."),
    (
        "e.javapath",
        "{0} isn't a Java 25 or newer (java home or java binary).",
        "{0} — не Java 25 или новее (папка Java или файл java).",
    ),
    (
        "e.platform",
        "No Java download for this system ({0}); install a Java 25 and pass --java.",
        "Для этой системы ({0}) Java не скачать; установите Java 25 и укажите --java.",
    ),
    (
        "e.noprofiles",
        "{0} has no launcher_profiles.json and no versions folder: is it a .minecraft folder?",
        "В {0} нет ни launcher_profiles.json, ни папки versions: это точно папка .minecraft?",
    ),
];

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn tags() {
        assert_eq!(Lang::from_tag("ru_RU.UTF-8"), Some(Lang::Ru));
        assert_eq!(Lang::from_tag("uk-UA"), Some(Lang::Ru));
        assert_eq!(Lang::from_tag("en_US"), Some(Lang::En));
        assert_eq!(Lang::from_tag("de"), Some(Lang::En));
        assert_eq!(Lang::from_tag(""), None);
    }

    #[test]
    fn every_key_once_and_both_languages() {
        let mut seen = std::collections::HashSet::new();
        for (k, en, ru) in TABLE {
            assert!(seen.insert(*k), "duplicate key {k}");
            assert!(!en.is_empty() && !ru.is_empty(), "{k}");
            // Same placeholders in both.
            for i in 0..4 {
                let p = format!("{{{i}}}");
                assert_eq!(en.contains(&p), ru.contains(&p), "{k}: {p}");
            }
        }
    }

    #[test]
    fn args() {
        let m = msg!("e.noinstance", "X");
        assert_eq!(m.text(Lang::En), "No instance called \"X\".");
        assert_eq!(m.text(Lang::Ru), "Нет сборки с названием «X».");
    }
}
