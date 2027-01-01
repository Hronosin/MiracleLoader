//! Sacerdos Miraculi's window (the installer's, before 1.54), three tabs: installing, the
//! instances (updates, importing, folders), about. egui for the widgets, winit for the window, the CPU for the pixels
//! (see `raster`). Everything it does goes through the library, as the headless mode does.

use crate::raster::Raster;
use egui::{Color32, RichText};
use miracle_installer::*;
use std::num::NonZeroU32;
use std::path::PathBuf;
use std::rc::Rc;
use std::sync::mpsc;
use std::time::{Duration, Instant};
use winit::application::ApplicationHandler;
use winit::event::WindowEvent;
use winit::event_loop::{ActiveEventLoop, ControlFlow, EventLoop, EventLoopProxy};
use winit::window::{Window, WindowId};

const ICON_PNG: &[u8] = include_bytes!("../../../docs/icon.png");
const ACCENT: Color32 = Color32::from_rgb(0x6a, 0x4c, 0xc9);
const ERROR: Color32 = Color32::from_rgb(0xc0, 0x2b, 0x2b);
const OK: Color32 = Color32::from_rgb(0x2e, 0x7d, 0x32);
const WARN: Color32 = Color32::from_rgb(0xb2, 0x6a, 0x00);

pub fn run(lang: Option<Lang>) -> std::result::Result<(), String> {
    let event_loop = EventLoop::<()>::with_user_event().build().map_err(|e| e.to_string())?;
    let proxy = event_loop.create_proxy();
    let mut shell = Shell { proxy, window: None, state: App::new(lang.unwrap_or_else(Lang::system)) };
    event_loop.run_app(&mut shell).map_err(|e| e.to_string())
}

// --- the window -------------------------------------------------------------------------------

struct Surface {
    window: Rc<Window>,
    surface: softbuffer::Surface<Rc<Window>, Rc<Window>>,
    egui: egui_winit::State,
    raster: Raster,
    next_repaint: Option<Instant>,
}

struct Shell {
    proxy: EventLoopProxy<()>,
    window: Option<Surface>,
    state: App,
}

fn icon() -> Option<winit::window::Icon> {
    let decoder = png::Decoder::new(std::io::Cursor::new(ICON_PNG));
    let mut reader = decoder.read_info().ok()?;
    let mut buf = vec![0; reader.output_buffer_size()];
    let info = reader.next_frame(&mut buf).ok()?;
    if info.color_type != png::ColorType::Rgba || info.bit_depth != png::BitDepth::Eight {
        return None;
    }
    buf.truncate(info.buffer_size());
    winit::window::Icon::from_rgba(buf, info.width, info.height).ok()
}

impl ApplicationHandler for Shell {
    fn resumed(&mut self, el: &ActiveEventLoop) {
        if self.window.is_some() {
            return;
        }
        let attrs = Window::default_attributes()
            .with_title(Msg::new("title", &[&payload::VERSION]).text(self.state.lang))
            .with_inner_size(winit::dpi::LogicalSize::new(780.0, 640.0))
            .with_min_inner_size(winit::dpi::LogicalSize::new(560.0, 480.0))
            .with_window_icon(icon());
        let window = match el.create_window(attrs) {
            Ok(w) => Rc::new(w),
            Err(e) => {
                eprintln!("window: {e}");
                el.exit();
                return;
            }
        };
        let context = match softbuffer::Context::new(window.clone()) {
            Ok(c) => c,
            Err(e) => {
                eprintln!("softbuffer: {e}");
                el.exit();
                return;
            }
        };
        let surface = softbuffer::Surface::new(&context, window.clone()).expect("a software surface");
        let ctx = egui::Context::default();
        style(&ctx);
        let proxy = self.proxy.clone();
        ctx.set_request_repaint_callback(move |_| {
            let _ = proxy.send_event(());
        });
        self.state.ctx = Some(ctx.clone());
        let egui =
            egui_winit::State::new(ctx, egui::ViewportId::ROOT, &*window, Some(window.scale_factor() as f32), None, Some(4096));
        window.request_redraw();
        self.window = Some(Surface { window, surface, egui, raster: Raster::default(), next_repaint: None });
    }

    fn user_event(&mut self, _el: &ActiveEventLoop, _e: ()) {
        if let Some(w) = &self.window {
            w.window.request_redraw();
        }
    }

    fn about_to_wait(&mut self, el: &ActiveEventLoop) {
        match self.window.as_ref().and_then(|w| w.next_repaint) {
            Some(t) if t <= Instant::now() => {
                self.window.as_mut().unwrap().next_repaint = None;
                self.window.as_ref().unwrap().window.request_redraw();
                el.set_control_flow(ControlFlow::Wait);
            }
            Some(t) => el.set_control_flow(ControlFlow::WaitUntil(t)),
            None => el.set_control_flow(ControlFlow::Wait),
        }
    }

    fn window_event(&mut self, el: &ActiveEventLoop, _id: WindowId, event: WindowEvent) {
        let Some(s) = self.window.as_mut() else { return };
        let response = s.egui.on_window_event(&s.window, &event);
        match event {
            WindowEvent::CloseRequested => {
                if !self.state.busy() {
                    el.exit();
                }
            }
            WindowEvent::RedrawRequested => {
                let input = s.egui.take_egui_input(&s.window);
                let ctx = s.egui.egui_ctx().clone();
                let out = ctx.run_ui(input, |ui| self.state.ui(ui, &s.window));
                s.egui.handle_platform_output(&s.window, out.platform_output);
                let size = s.window.inner_size();
                let (Some(w), Some(h)) = (NonZeroU32::new(size.width), NonZeroU32::new(size.height)) else { return };
                if s.surface.resize(w, h).is_err() {
                    return;
                }
                s.raster.set_textures(&out.textures_delta);
                let prims = ctx.tessellate(out.shapes, out.pixels_per_point);
                if let Ok(mut buf) = s.surface.buffer_mut() {
                    let bg = ctx.global_style().visuals.panel_fill;
                    let clear = (bg.r() as u32) << 16 | (bg.g() as u32) << 8 | bg.b() as u32;
                    s.raster.paint(&prims, out.pixels_per_point, w.get() as usize, h.get() as usize, &mut buf, clear);
                    let _ = buf.present();
                }
                s.raster.free_textures(&out.textures_delta);
                let delay = out.viewport_output.get(&egui::ViewportId::ROOT).map(|v| v.repaint_delay).unwrap_or(Duration::MAX);
                s.next_repaint = if delay < Duration::from_secs(3600) { Some(Instant::now() + delay) } else { None };
            }
            _ => {
                if response.repaint {
                    s.window.request_redraw();
                }
            }
        }
    }
}

fn style(ctx: &egui::Context) {
    ctx.set_visuals(egui::Visuals::light());
    ctx.all_styles_mut(|s| {
        s.spacing.item_spacing = egui::vec2(8.0, 7.0);
        s.spacing.button_padding = egui::vec2(12.0, 5.0);
        s.visuals.selection.bg_fill = ACCENT;
        s.visuals.selection.stroke = egui::Stroke::new(1.5, Color32::WHITE);
        s.visuals.panel_fill = Color32::from_gray(238);
        s.visuals.widgets.inactive.bg_fill = Color32::from_gray(222);
        s.visuals.widgets.inactive.weak_bg_fill = Color32::from_gray(226);
        s.visuals.widgets.inactive.bg_stroke = egui::Stroke::new(1.0, Color32::from_gray(150));
        s.visuals.widgets.inactive.fg_stroke = egui::Stroke::new(1.5, Color32::from_gray(40));
        s.visuals.widgets.noninteractive.fg_stroke = egui::Stroke::new(1.0, Color32::from_gray(30));
        s.visuals.hyperlink_color = ACCENT;
        use egui::{FontFamily, FontId, TextStyle};
        s.text_styles.insert(TextStyle::Body, FontId::new(15.0, FontFamily::Proportional));
        s.text_styles.insert(TextStyle::Button, FontId::new(15.0, FontFamily::Proportional));
        s.text_styles.insert(TextStyle::Small, FontId::new(12.5, FontFamily::Proportional));
        s.text_styles.insert(TextStyle::Heading, FontId::new(22.0, FontFamily::Proportional));
    });
}

// --- the installer's state ----------------------------------------------------------------------

enum Line {
    Step(Msg),
    Note(Msg),
    Error(Error),
    Done(Msg),
}

enum Report {
    Event(Event),
    Finished(Result<Msg>),
}

#[derive(Clone, Copy, PartialEq)]
enum Tab {
    Install,
    Instances,
    About,
}

#[derive(Clone, PartialEq)]
enum JavaStatus {
    Launcher,
    Instance(String),
    Found(String),
    Download,
}

struct App {
    lang: Lang,
    ctx: Option<egui::Context>,
    env: Env,
    launchers: Vec<Launcher>,
    launcher: usize,
    instances: Vec<mmc::Instance>,
    /// Index into `instances`; None: a new one.
    instance: Option<usize>,
    new_name: String,
    version: String,
    installed_versions: Vec<(String, String)>,
    extras: Extras,
    java: Option<JavaStatus>,
    found_java: Option<Option<java::Java>>,
    running: Vec<String>,
    checked_running: Option<Instant>,
    job: Option<mpsc::Receiver<Report>>,
    progress: Option<(u64, u64)>,
    log: Vec<Line>,
    bad_folder: Option<Msg>,
    /// What keeps the selected instance (from another machine) from starting here.
    problems: Vec<repair::Problem>,
    tab: Tab,
    /// GitHub's releases, once asked for.
    releases: Option<Vec<releases::Release>>,
    releases_job: Option<mpsc::Receiver<Result<Vec<releases::Release>>>>,
    releases_error: Option<Error>,
    /// The version to install: None, the one inside.
    chosen: Option<String>,
    /// Where MiracleLoader is, in the chosen launcher.
    installed: Vec<releases::Installed>,
}

impl App {
    fn new(lang: Lang) -> App {
        let env = Env::current();
        let mut app = App {
            lang,
            ctx: None,
            launchers: detect::detect(&env),
            env,
            launcher: 0,
            instances: Vec::new(),
            instance: None,
            new_name: "MiracleLoader".into(),
            version: versions::SUPPORTED[0].into(),
            installed_versions: Vec::new(),
            extras: Extras::default(),
            java: None,
            found_java: None,
            running: Vec::new(),
            checked_running: None,
            job: None,
            progress: None,
            log: Vec::new(),
            bad_folder: None,
            problems: Vec::new(),
            tab: Tab::Install,
            releases: None,
            releases_job: None,
            releases_error: None,
            chosen: None,
            installed: Vec::new(),
        };
        app.select_launcher(0);
        app
    }

    fn t(&self, key: &'static str) -> String {
        i18n::tr(self.lang, key)
    }

    fn busy(&self) -> bool {
        self.job.is_some()
    }

    fn current(&self) -> Option<&Launcher> {
        self.launchers.get(self.launcher)
    }

    fn select_launcher(&mut self, i: usize) {
        self.launcher = i;
        self.found_java = None;
        self.refresh();
    }

    /// Re-reads the chosen launcher's instances (after an install, or when asked).
    fn refresh(&mut self) {
        let Some(l) = self.current().cloned() else { return };
        let keep = self.instance.and_then(|i| self.instances.get(i)).map(|i| i.dir.clone());
        if l.kind.is_mmc() {
            self.instances = mmc::instances(&l.root);
            self.instance = match keep {
                Some(d) => self.instances.iter().position(|i| i.dir == d),
                // The newest Minecraft without another loader.
                None => (0..self.instances.len()).filter(|&n| self.instances[n].other_loader.is_none()).max_by(|&a, &b| {
                    let v = |n: usize| self.instances[n].minecraft.clone().unwrap_or_default();
                    versions::compare(&v(a), &v(b)).then(b.cmp(&a))
                }),
            };
        } else {
            self.instances.clear();
            self.instance = None;
            self.installed_versions = official::installed(&l.root);
        }
        self.checked_running = None;
        self.update_java();
        self.update_problems();
        self.installed = self.current().map(releases::installed).unwrap_or_default();
    }

    /// The version installing brings: the one chosen, else the one inside.
    fn target_version(&self) -> String {
        self.chosen.clone().unwrap_or_else(|| payload::VERSION.to_string())
    }

    /// The chosen release's payload (downloaded and checked, in the job), or the one inside.
    fn payload_job(&self) -> impl Fn(&mut dyn FnMut(Event)) -> Result<Payload> + Send + 'static {
        let release = self.chosen.as_ref().and_then(|v| self.releases.as_ref()?.iter().find(|r| &r.version == v).cloned());
        move |events| match &release {
            Some(r) => releases::payload(r, &releases::cache_dir(&Env::current()), events),
            None => Ok(Payload::embedded()),
        }
    }

    fn fetch_releases(&mut self) {
        if self.releases_job.is_some() {
            return;
        }
        let (tx, rx) = mpsc::channel();
        let ctx = self.ctx.clone();
        self.releases_error = None;
        self.releases_job = Some(rx);
        std::thread::spawn(move || {
            let _ = tx.send(releases::list());
            if let Some(c) = ctx {
                c.request_repaint();
            }
        });
    }

    fn poll_releases(&mut self) {
        let Some(rx) = &self.releases_job else { return };
        if let Ok(r) = rx.try_recv() {
            self.releases_job = None;
            match r {
                Ok(list) => self.releases = Some(list),
                Err(e) => self.releases_error = Some(e),
            }
        }
    }

    fn update_all(&mut self) {
        let Some(l) = self.current().cloned() else { return };
        let old = releases::outdated(&self.installed, &self.target_version());
        if old.is_empty() {
            return;
        }
        let get = self.payload_job();
        self.job(move |events| {
            let payload = get(events)?;
            releases::update(&l, &old, &payload, events)?;
            let names: Vec<&str> = old.iter().map(|i| i.name.as_str()).collect();
            Ok(msg!("done.update", names.join(", ")))
        });
    }

    fn import(&mut self, zip: PathBuf) {
        let Some(l) = self.current().cloned().filter(|l| l.kind.is_mmc()) else { return };
        self.job(move |events| {
            let dir = repair::import(&l, &zip, events)?;
            let name = mmc::read_instance(&dir)?.name;
            let problems = repair::check(&l, &dir);
            if !problems.is_empty() {
                repair::fix(&l, &dir, &problems, events)?;
            }
            Ok(msg!("r.imported", name))
        });
    }

    fn pick_zip(&mut self) {
        if let Some(zip) = rfd::FileDialog::new().set_title(self.t("import.title")).add_filter("zip", &["zip"]).pick_file() {
            self.import(zip);
        }
    }

    fn update_problems(&mut self) {
        self.problems = match (self.current(), self.instance.and_then(|i| self.instances.get(i))) {
            (Some(l), Some(i)) if l.kind.is_mmc() => repair::check(l, &i.dir),
            _ => Vec::new(),
        };
    }

    fn selected_minecraft(&self) -> String {
        match self.instance.and_then(|i| self.instances.get(i)) {
            Some(i) => i.minecraft.clone().unwrap_or_default(),
            None => self.version.clone(),
        }
    }

    /// What "auto" will do about Java, shown before installing.
    fn update_java(&mut self) {
        let Some(l) = self.current().cloned() else {
            self.java = None;
            return;
        };
        if l.kind == Kind::Official {
            self.java = Some(JavaStatus::Launcher);
            return;
        }
        let mc = self.selected_minecraft();
        if versions::game_java(&mc) >= java::NEEDED {
            if let Some(i) = self.instance.and_then(|i| self.instances.get(i)) {
                if let Some(j) = mmc::instance_java(&i.dir).and_then(|p| java::from_path(&p)).filter(|j| j.major >= java::NEEDED)
                {
                    self.java = Some(JavaStatus::Instance(j.version));
                    return;
                }
                if l.kind == Kind::Prism && mmc::prism_fetches_java(&l.root, &i.dir) {
                    self.java = Some(JavaStatus::Launcher);
                    return;
                }
            } else if l.kind == Kind::Prism {
                let g = mmc::global_cfg(&l.root, Kind::Prism);
                if g.get_bool("AutomaticJavaSwitch").unwrap_or(false) && g.get_bool("AutomaticJavaDownload").unwrap_or(false) {
                    self.java = Some(JavaStatus::Launcher);
                    return;
                }
            }
        }
        let found = self.found_java.get_or_insert_with(|| find_java(&l, &self.env)).clone();
        self.java = Some(match found {
            Some(j) => JavaStatus::Found(j.version),
            None => JavaStatus::Download,
        });
    }

    fn check_running(&mut self) {
        if self.checked_running.is_some_and(|t| t.elapsed() < Duration::from_secs(2)) {
            return;
        }
        self.checked_running = Some(Instant::now());
        self.running = self.current().map(|l| launcher_running(l.kind)).unwrap_or_default();
    }

    fn target(&self) -> Option<Target> {
        let l = self.current()?;
        Some(if l.kind == Kind::Official {
            Target::Version(self.version.clone())
        } else {
            match self.instance.and_then(|i| self.instances.get(i)) {
                Some(i) => Target::Instance(i.dir.clone()),
                None => Target::NewInstance { name: self.new_name.trim().to_string(), minecraft: self.version.clone() },
            }
        })
    }

    fn installed_here(&self) -> bool {
        match self.current().map(|l| l.kind) {
            Some(Kind::Official) => self.installed_versions.iter().any(|(mc, _)| *mc == self.version),
            Some(_) => self.instance.and_then(|i| self.instances.get(i)).is_some_and(|i| i.miracle.is_some()),
            None => false,
        }
    }

    /// Runs the work on its own thread, its events into the log.
    fn job(&mut self, work: impl FnOnce(&mut dyn FnMut(Event)) -> Result<Msg> + Send + 'static) {
        let (tx, rx) = mpsc::channel();
        let ctx = self.ctx.clone();
        self.log.clear();
        self.progress = None;
        self.job = Some(rx);
        std::thread::spawn(move || {
            let wake = || {
                if let Some(c) = &ctx {
                    c.request_repaint();
                }
            };
            let mut events = |e: Event| {
                let _ = tx.send(Report::Event(e));
                wake();
            };
            let result = work(&mut events);
            let _ = tx.send(Report::Finished(result));
            wake();
        });
    }

    fn repair(&mut self) {
        let (Some(l), Some(i)) = (self.current().cloned(), self.instance.and_then(|i| self.instances.get(i)).cloned()) else {
            return;
        };
        let problems = self.problems.clone();
        self.job(move |events| repair::fix(&l, &i.dir, &problems, events).map(|_| msg!("r.done", i.name)));
    }

    fn share(&mut self) {
        let (Some(l), Some(i)) = (self.current().cloned(), self.instance.and_then(|i| self.instances.get(i)).cloned()) else {
            return;
        };
        let Some(out) = rfd::FileDialog::new()
            .set_title(self.t("share.title"))
            .set_file_name(format!("{}.zip", mmc::folder_name(&i.name)))
            .add_filter("zip", &["zip"])
            .save_file()
        else {
            return;
        };
        self.job(move |events| {
            repair::share(&l, &i.dir, &out, false, events).map(|n| msg!("r.shared", out.display(), n))
        });
    }

    fn start(&mut self, uninstalling: bool) {
        let (Some(l), Some(target)) = (self.current().cloned(), self.target()) else { return };
        let extras = self.extras;
        let get = self.payload_job();
        self.job(move |events| {
            let payload = if uninstalling { Payload::embedded() } else { get(events)? };
            if uninstalling {
                uninstall(&l, &target, &payload, events).map(|(o, had)| {
                    if had {
                        msg!("done.uninstall", o.name)
                    } else {
                        msg!("done.nothing", o.name)
                    }
                })
            } else {
                let req = Request { launcher: l, target, extras, java: JavaChoice::Auto };
                install(&req, &payload, events).map(|o| msg!("done.install", o.name))
            }
        });
    }

    fn poll(&mut self) {
        let Some(rx) = &self.job else { return };
        let mut finished = None;
        while let Ok(r) = rx.try_recv() {
            match r {
                Report::Event(Event::Step(m)) => self.log.push(Line::Step(m)),
                Report::Event(Event::Note(m)) => self.log.push(Line::Note(m)),
                Report::Event(Event::Progress(d, t)) => self.progress = Some((d, t)),
                Report::Finished(r) => finished = Some(r),
            }
        }
        if let Some(r) = finished {
            self.job = None;
            self.progress = None;
            match r {
                Ok(m) => self.log.push(Line::Done(m)),
                Err(e) => self.log.push(Line::Error(e)),
            }
            let new_name = self.new_name.clone();
            self.refresh();
            // A new instance is now one of the list: select it.
            if let Some(i) = self.instances.iter().position(|i| i.name == new_name.trim()) {
                if self.instance.is_none() {
                    self.instance = Some(i);
                }
            }
        }
    }

    fn browse(&mut self) {
        let Some(dir) = rfd::FileDialog::new().set_title(self.t("launcher.browse.title")).pick_folder() else { return };
        self.add_folder(dir);
    }

    fn add_folder(&mut self, dir: PathBuf) {
        match detect::identify(&dir) {
            Some(l) => {
                let i = match self.launchers.iter().position(|o| o.root == l.root) {
                    Some(i) => i,
                    None => {
                        self.launchers.push(l);
                        self.launchers.len() - 1
                    }
                };
                self.bad_folder = None;
                self.select_launcher(i);
            }
            None => self.bad_folder = Some(msg!("launcher.browse.bad", dir.display())),
        }
    }

    // --- drawing ---

    fn ui(&mut self, root: &mut egui::Ui, window: &Window) {
        self.poll();
        self.poll_releases();
        self.check_running();
        // A zip dropped on the window: an instance to import.
        let dropped: Vec<PathBuf> = root.ctx().input(|i| i.raw.dropped_files.iter().map(|f| f.path().to_path_buf()).filter(|p| !p.as_os_str().is_empty()).collect());
        if let Some(zip) = dropped.into_iter().find(|p| p.extension().is_some_and(|e| e.eq_ignore_ascii_case("zip"))) {
            if !self.busy() {
                self.tab = Tab::Instances;
                self.import(zip);
            }
        }
        let title = Msg::new("title", &[&payload::VERSION]).text(self.lang);
        window.set_title(&title);
        let frame = egui::Frame::new().fill(root.visuals().panel_fill).inner_margin(egui::Margin::symmetric(22, 16));
        frame.show(root, |ui| {
            ui.set_min_size(ui.available_size());
            self.header(ui);
            self.tabs(ui);
            ui.add_space(4.0);
            let tab = self.tab;
            egui::ScrollArea::vertical()
                .auto_shrink([false, true])
                .max_height(ui.available_height() - if self.log.is_empty() && self.progress.is_none() { 92.0 } else { 212.0 })
                .show(ui, |ui| {
                    ui.add_enabled_ui(!self.busy(), |ui| match tab {
                        Tab::Install => {
                            self.launcher_section(ui);
                            ui.add_space(6.0);
                            self.target_section(ui);
                            ui.add_space(6.0);
                            self.options_section(ui);
                        }
                        Tab::Instances => {
                            self.launcher_section(ui);
                            ui.add_space(6.0);
                            self.instances_section(ui);
                        }
                        Tab::About => self.about_section(ui),
                    });
                });
            ui.separator();
            match tab {
                Tab::Install => self.actions(ui),
                _ => self.progress_row(ui),
            }
            self.log_view(ui);
            self.footer(ui);
        });
        if self.busy() {
            root.ctx().request_repaint_after(Duration::from_millis(100));
        } else {
            root.ctx().request_repaint_after(Duration::from_secs(2));
        }
    }

    fn header(&mut self, ui: &mut egui::Ui) {
        ui.horizontal(|ui| {
            ui.label(RichText::new("Sacerdos Miraculi").heading().strong().color(ACCENT));
            ui.label(RichText::new(payload::VERSION).heading().weak());
            ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                let before = self.lang;
                ui.selectable_value(&mut self.lang, Lang::En, "English");
                ui.selectable_value(&mut self.lang, Lang::Ru, "Русский");
                if before != self.lang {
                    ui.ctx().request_repaint();
                }
            });
        });
        ui.label(
            RichText::new(if self.lang == Lang::Ru {
                "Miracle Hub: ставит, обновляет и чинит MiracleLoader в лаунчерах. Java 25 найдётся или скачается сама."
            } else {
                "Miracle Hub: installs, updates and repairs MiracleLoader in your launchers. Java 25 is found, or downloaded, by itself."
            })
            .weak(),
        );
    }

    fn tabs(&mut self, ui: &mut egui::Ui) {
        ui.add_space(2.0);
        ui.horizontal(|ui| {
            for (tab, key) in [(Tab::Install, "tab.install"), (Tab::Instances, "tab.instances"), (Tab::About, "tab.about")] {
                let text = RichText::new(i18n::tr(self.lang, key)).size(16.0);
                let text = if self.tab == tab { text.strong().color(Color32::WHITE) } else { text };
                if ui.selectable_label(self.tab == tab, text).clicked() {
                    self.tab = tab;
                    if tab == Tab::Instances {
                        self.refresh();
                    }
                }
            }
        });
    }

    /// The instances tab: where MiracleLoader is, what's older than the version chosen, importing.
    fn instances_section(&mut self, ui: &mut egui::Ui) {
        let lang = self.lang;
        let Some(l) = self.current().cloned() else { return };
        let target = self.target_version();
        let installed = self.installed.clone();
        let old = releases::outdated(&installed, &target).len();
        let mut update = false;
        let mut open: Option<PathBuf> = None;
        let mut import = false;
        Self::section(ui, i18n::tr(lang, "step.installed"), |ui| {
            if installed.is_empty() {
                ui.label(RichText::new(i18n::tr(lang, "installed.none")).weak());
            }
            egui::Grid::new("installed").num_columns(4).spacing([14.0, 6.0]).striped(true).show(ui, |ui| {
                for i in &installed {
                    let stale = i.version == "?" || versions::compare(&i.version, &target).is_lt();
                    ui.label(RichText::new(&i.name).strong());
                    ui.label(format!("Minecraft {}", i.minecraft));
                    let v = RichText::new(format!("MiracleLoader {}", i.version));
                    ui.label(if stale { v.color(WARN) } else { v.color(OK) });
                    let dir = match &i.target {
                        Target::Instance(d) => Some(mmc::game_dir(d)),
                        Target::Version(mc) => Some(official::game_dir(&l.root, mc)),
                        Target::NewInstance { .. } => None,
                    };
                    if let Some(d) = dir {
                        if ui.small_button(i18n::tr(lang, "btn.folder")).clicked() {
                            open = Some(d);
                        }
                    }
                    ui.end_row();
                }
            });
            if old > 0 {
                let text = Msg::new("btn.update", &[&old, &target]).text(lang);
                let button = egui::Button::new(RichText::new(text).strong().color(Color32::WHITE)).fill(ACCENT);
                if ui.add(button).clicked() {
                    update = true;
                }
            } else if !installed.is_empty() {
                ui.label(RichText::new(Msg::new("done.uptodate", &[&target]).text(lang)).color(OK));
            }
        });
        if l.kind.is_mmc() {
            ui.add_space(6.0);
            Self::section(ui, i18n::tr(lang, "step.import"), |ui| {
                ui.label(RichText::new(i18n::tr(lang, "import.hint")).weak());
                if ui.button(i18n::tr(lang, "btn.import")).clicked() {
                    import = true;
                }
            });
        }
        if let Some(d) = open {
            open_folder(&d);
        }
        if update {
            self.update_all();
        }
        if import {
            self.pick_zip();
        }
    }

    /// The about tab: what this program is, where it came from, and whether a newer one is out.
    fn about_section(&mut self, ui: &mut egui::Ui) {
        let lang = self.lang;
        let newest = self.releases.as_ref().and_then(|r| r.first().map(|r| r.version.clone()));
        let checking = self.releases_job.is_some();
        let error = self.releases_error.clone();
        let mut check = false;
        Self::section(ui, "Sacerdos Miraculi (Miracle Hub)".into(), |ui| {
            ui.label(i18n::tr(lang, "about.what"));
            ui.label(RichText::new(i18n::tr(lang, "about.name")).weak().small());
            ui.add_space(4.0);
            ui.label(format!("{} {}", i18n::tr(lang, "about.version"), payload::VERSION));
            ui.add(egui::Label::new(RichText::new(format!("{} {}", i18n::tr(lang, "about.commit"), payload::COMMIT)).monospace().small()).selectable(true));
            ui.horizontal(|ui| {
                ui.hyperlink_to("GitHub", format!("https://github.com/{}", releases::REPO));
                ui.hyperlink_to(i18n::tr(lang, "about.releases"), format!("https://github.com/{}/releases", releases::REPO));
            });
        });
        ui.add_space(6.0);
        Self::section(ui, i18n::tr(lang, "step.updates"), |ui| {
            match (&newest, checking) {
                (_, true) => {
                    ui.horizontal(|ui| {
                        ui.spinner();
                        ui.label(i18n::tr(lang, "busy"));
                    });
                }
                (Some(v), _) if versions::compare(v, payload::VERSION).is_gt() => {
                    ui.label(RichText::new(Msg::new("about.newer", &[v]).text(lang)).color(WARN).strong());
                    ui.hyperlink_to(
                        Msg::new("about.page", &[v]).text(lang),
                        format!("https://github.com/{}/releases/tag/v{v}", releases::REPO),
                    );
                }
                (Some(_), _) => {
                    ui.label(RichText::new(i18n::tr(lang, "about.latest")).color(OK));
                }
                (None, _) => {}
            }
            if let Some(e) = &error {
                ui.label(RichText::new(e.text(lang)).color(ERROR));
            }
            if ui.add_enabled(!checking, egui::Button::new(i18n::tr(lang, "btn.check"))).clicked() {
                check = true;
            }
            ui.label(RichText::new(i18n::tr(lang, "about.network")).weak().small());
        });
        if check {
            self.fetch_releases();
        }
    }

    fn progress_row(&mut self, ui: &mut egui::Ui) {
        if self.busy() {
            ui.horizontal(|ui| {
                ui.spinner();
                ui.label(i18n::tr(self.lang, "busy"));
            });
        }
        if let Some((d, t)) = self.progress {
            let frac = if t > 0 { d as f32 / t as f32 } else { 0.0 };
            ui.add(egui::ProgressBar::new(frac).show_percentage().desired_width(ui.available_width()));
        }
    }

    /// This program's SHA-256, to compare with the release page's (selectable, to copy).
    fn footer(&mut self, ui: &mut egui::Ui) {
        ui.add_space(4.0);
        let hash = payload::own_sha256().unwrap_or("?");
        let short = &payload::COMMIT[..payload::COMMIT.len().min(12)];
        let label = if self.lang == Lang::Ru { "SHA-256 этой программы" } else { "This program's SHA-256" };
        ui.horizontal(|ui| {
            ui.label(RichText::new(format!("{label}:")).small().weak());
            ui.add(egui::Label::new(RichText::new(hash).small().monospace().weak()).selectable(true));
        });
        let note = if self.lang == Lang::Ru {
            format!("Сверьте с указанным на странице релиза v{} · коммит {short}", payload::VERSION)
        } else {
            format!("Compare it with the one on the v{} release page · commit {short}", payload::VERSION)
        };
        ui.label(RichText::new(note).small().weak());
    }

    fn section(ui: &mut egui::Ui, title: String, body: impl FnOnce(&mut egui::Ui)) {
        egui::Frame::group(ui.style())
            .fill(Color32::WHITE)
            .stroke(egui::Stroke::new(1.0, Color32::from_gray(205)))
            .corner_radius(6.0)
            .inner_margin(10.0)
            .show(ui, |ui| {
                ui.set_width(ui.available_width());
                ui.label(RichText::new(title).strong().size(16.0));
                ui.add_space(2.0);
                body(ui);
            });
    }

    fn launcher_section(&mut self, ui: &mut egui::Ui) {
        let title = self.t("step.launcher");
        let mut pick = None;
        let mut browse = false;
        let mut refresh = false;
        let lang = self.lang;
        let launchers = self.launchers.clone();
        let current = self.launcher;
        let bad = self.bad_folder.clone();
        Self::section(ui, title, |ui| {
            if launchers.is_empty() {
                ui.label(RichText::new(i18n::tr(lang, "launcher.none")).color(WARN));
            }
            for (i, l) in launchers.iter().enumerate() {
                let mut name = i18n::tr(lang, l.kind.msg_key());
                if l.flatpak {
                    name.push_str(" (Flatpak)");
                }
                ui.horizontal(|ui| {
                    if ui.radio(current == i, RichText::new(name).strong()).clicked() {
                        pick = Some(i);
                    }
                    ui.label(RichText::new(l.root.display().to_string()).small().weak());
                });
            }
            ui.horizontal(|ui| {
                browse = ui.button(i18n::tr(lang, "launcher.browse")).clicked();
                refresh = ui.button(i18n::tr(lang, "btn.refresh")).clicked();
            });
            if let Some(b) = &bad {
                ui.label(RichText::new(b.text(lang)).color(ERROR));
            }
            if launchers.get(current).is_some_and(|l| l.kind == Kind::Official) {
                ui.label(RichText::new(i18n::tr(lang, "official.note")).small().weak());
            }
        });
        if let Some(i) = pick {
            self.select_launcher(i);
        }
        if browse {
            self.browse();
        }
        if refresh {
            let env = self.env.clone();
            let keep = self.current().map(|l| l.root.clone());
            let mut found = detect::detect(&env);
            for l in &self.launchers {
                if !found.iter().any(|f| f.root == l.root) {
                    found.push(l.clone());
                }
            }
            self.launchers = found;
            let i = keep.and_then(|r| self.launchers.iter().position(|l| l.root == r)).unwrap_or(0);
            self.select_launcher(i);
        }
    }

    fn version_combo(ui: &mut egui::Ui, id: &str, version: &mut String) -> bool {
        let mut changed = false;
        egui::ComboBox::from_id_salt(id).selected_text(version.clone()).show_ui(ui, |ui| {
            for v in versions::SUPPORTED {
                changed |= ui.selectable_value(version, v.to_string(), *v).changed();
            }
        });
        changed
    }

    fn target_section(&mut self, ui: &mut egui::Ui) {
        let Some(l) = self.current().cloned() else { return };
        let lang = self.lang;
        if l.kind == Kind::Official {
            let mut changed = false;
            let installed = self.installed_versions.clone();
            let mut version = self.version.clone();
            Self::section(ui, i18n::tr(lang, "step.version"), |ui| {
                ui.horizontal(|ui| {
                    ui.label(i18n::tr(lang, "instance.version"));
                    changed = Self::version_combo(ui, "official-version", &mut version);
                });
                for (mc, loader) in &installed {
                    ui.label(
                        RichText::new(format!("• {}: MiracleLoader {loader}", official::profile_name(mc))).color(OK).small(),
                    );
                }
            });
            if changed {
                self.version = version;
                self.update_java();
            }
            return;
        }
        let mut pick: Option<Option<usize>> = None;
        let instances = self.instances.clone();
        let selected = self.instance;
        let mut name = self.new_name.clone();
        let mut version = self.version.clone();
        let mut version_changed = false;
        let problems = self.problems.clone();
        let idle = !self.busy();
        let mut fix = false;
        Self::section(ui, i18n::tr(lang, "step.instance"), |ui| {
            if instances.is_empty() {
                ui.label(RichText::new(i18n::tr(lang, "instance.none")).weak());
            }
            let shown = |i: &mmc::Instance| -> String {
                let mut s = format!("{}  —  Minecraft {}", i.name, i.minecraft.as_deref().unwrap_or("?"));
                if let Some(v) = &i.miracle {
                    s.push_str(&format!("  ·  {}", Msg::new("instance.installed", &[v]).text(lang)));
                }
                if let Some(o) = &i.other_loader {
                    s.push_str(&format!("  ·  {}", Msg::new("instance.other", &[o]).text(lang)));
                }
                s
            };
            let current_text = match selected.and_then(|i| instances.get(i)) {
                Some(i) => shown(i),
                None => format!("+ {}", i18n::tr(lang, "instance.new")),
            };
            egui::ComboBox::from_id_salt("instance").width(ui.available_width() - 8.0).selected_text(current_text).show_ui(
                ui,
                |ui| {
                    for (n, i) in instances.iter().enumerate() {
                        let text = RichText::new(shown(i));
                        let text = if i.other_loader.is_some() { text.color(Color32::GRAY) } else { text };
                        if ui.selectable_label(selected == Some(n), text).clicked() {
                            pick = Some(Some(n));
                        }
                    }
                    if ui.selectable_label(selected.is_none(), format!("+ {}", i18n::tr(lang, "instance.new"))).clicked() {
                        pick = Some(None);
                    }
                },
            );
            match selected.and_then(|i| instances.get(i)) {
                None => {
                    ui.horizontal(|ui| {
                        ui.label(i18n::tr(lang, "instance.name"));
                        ui.add(egui::TextEdit::singleline(&mut name).desired_width(240.0));
                        ui.label(i18n::tr(lang, "instance.version"));
                        version_changed = Self::version_combo(ui, "new-version", &mut version);
                    });
                }
                Some(i) => {
                    if let Some(o) = &i.other_loader {
                        ui.label(RichText::new(Msg::new("e.loader", &[&i.name, o]).text(lang)).color(ERROR));
                    } else if let Some(mc) = i.minecraft.as_deref().filter(|v| !versions::is_supported(v)) {
                        ui.label(RichText::new(Msg::new("version.unsupported", &[&mc]).text(lang)).color(WARN));
                    }
                    if !problems.is_empty() {
                        ui.label(RichText::new(Msg::new("r.found", &[&i.name]).text(lang)).color(WARN).strong());
                        for p in &problems {
                            ui.label(RichText::new(format!("• {}", p.msg().text(lang))).color(WARN).small());
                        }
                        if ui.add_enabled(idle, egui::Button::new(i18n::tr(lang, "btn.repair"))).clicked() {
                            fix = true;
                        }
                    }
                }
            }
        });
        self.new_name = name;
        if version_changed {
            self.version = version;
            self.update_java();
        }
        if let Some(p) = pick {
            self.instance = p;
            self.update_java();
            self.update_problems();
        }
        if fix {
            self.repair();
        }
    }

    fn options_section(&mut self, ui: &mut egui::Ui) {
        let lang = self.lang;
        let mut extras = self.extras;
        let java = self.java.clone();
        let mc = match self.current().map(|l| l.kind) {
            Some(Kind::Official) => self.version.clone(),
            _ => self.selected_minecraft(),
        };
        let fits = |file: &str| !(versions::is_release(&mc) && versions::compare(&mc, payload::floor(file)).is_lt());
        let chosen = self.chosen.clone();
        let list = self.releases.clone();
        let fetching = self.releases_job.is_some();
        let mut new_choice: Option<Option<String>> = None;
        let mut fetch = false;
        Self::section(ui, i18n::tr(lang, "step.options"), |ui| {
            for (on, key, file) in [
                (&mut extras.toolchain, "opt.toolchain", "miracle-toolchain.jar"),
                (&mut extras.horizon, "opt.horizon", "event-horizon.jar"),
                (&mut extras.fabric, "opt.fabric", "miracle-embroidery.jar"),
            ] {
                if fits(file) {
                    ui.checkbox(on, i18n::tr(lang, key));
                } else {
                    let mut off = false;
                    ui.add_enabled(false, egui::Checkbox::new(&mut off, i18n::tr(lang, key)))
                        .on_disabled_hover_text(Msg::new("s.skip", &[&file, &payload::floor(file), &mc]).text(lang));
                }
            }
            if let Some(j) = java {
                let (text, color) = match j {
                    JavaStatus::Launcher => (i18n::tr(lang, "java.launcher"), OK),
                    JavaStatus::Instance(v) => (Msg::new("java.instance", &[&v]).text(lang), OK),
                    JavaStatus::Found(v) => (Msg::new("java.found", &[&v]).text(lang), OK),
                    JavaStatus::Download => (i18n::tr(lang, "java.download"), WARN),
                };
                ui.label(RichText::new(Msg::new("opt.java", &[&text]).text(lang)).color(color));
            }
            ui.horizontal(|ui| {
                ui.label(i18n::tr(lang, "opt.version"));
                let inside = Msg::new("version.inside", &[&payload::VERSION]).text(lang);
                let shown = chosen.clone().unwrap_or_else(|| inside.clone());
                egui::ComboBox::from_id_salt("loader-version").selected_text(shown).show_ui(ui, |ui| {
                    if ui.selectable_label(chosen.is_none(), &inside).clicked() {
                        new_choice = Some(None);
                    }
                    for r in list.iter().flatten().filter(|r| r.version != payload::VERSION) {
                        if ui.selectable_label(chosen.as_deref() == Some(&r.version), &r.version).clicked() {
                            new_choice = Some(Some(r.version.clone()));
                        }
                    }
                });
                if list.is_none() {
                    if fetching {
                        ui.spinner();
                    } else if ui.small_button(i18n::tr(lang, "btn.versions")).clicked() {
                        fetch = true;
                    }
                }
            });
            if let Some(v) = &chosen {
                ui.label(RichText::new(Msg::new("version.download", &[v]).text(lang)).weak().small());
            }
        });
        self.extras = extras;
        if let Some(c) = new_choice {
            self.chosen = c;
        }
        if fetch {
            self.fetch_releases();
        }
    }

    fn actions(&mut self, ui: &mut egui::Ui) {
        let lang = self.lang;
        let l = self.current().cloned();
        let blocked_by_loader = self.instance.and_then(|i| self.instances.get(i)).is_some_and(|i| i.other_loader.is_some());
        let running = l.as_ref().is_some_and(|l| l.kind.is_mmc()) && !self.running.is_empty();
        let new_without_name =
            l.as_ref().is_some_and(|l| l.kind.is_mmc()) && self.instance.is_none() && self.new_name.trim().is_empty();
        let can = l.is_some() && !self.busy() && !blocked_by_loader && !running && !new_without_name;
        if running {
            let kind = l.as_ref().map(|l| l.kind.msg_key()).unwrap_or("kind.prism");
            ui.label(
                RichText::new(Msg::new("e.running", &[&Msg::new(kind, &[]).text(lang), &self.running.join(", ")]).text(lang))
                    .color(ERROR),
            );
        }
        ui.horizontal(|ui| {
            let install =
                egui::Button::new(RichText::new(i18n::tr(lang, "btn.install")).size(17.0).strong().color(Color32::WHITE))
                    .fill(if can { ACCENT } else { Color32::from_gray(170) })
                    .min_size(egui::vec2(170.0, 34.0));
            if ui.add_enabled(can, install).clicked() {
                self.start(false);
            }
            let can_remove = can && self.installed_here();
            if ui
                .add_enabled(can_remove, egui::Button::new(i18n::tr(lang, "btn.uninstall")).min_size(egui::vec2(110.0, 34.0)))
                .clicked()
            {
                self.start(true);
            }
            let one = l.as_ref().is_some_and(|l| l.kind.is_mmc()) && self.instance.is_some();
            if ui
                .add_enabled(one && !self.busy(), egui::Button::new(i18n::tr(lang, "btn.share")).min_size(egui::vec2(110.0, 34.0)))
                .clicked()
            {
                self.share();
            }
            if self.busy() {
                ui.spinner();
                ui.label(i18n::tr(lang, "busy"));
            }
        });
        if let Some((d, t)) = self.progress {
            let frac = if t > 0 { d as f32 / t as f32 } else { 0.0 };
            ui.add(egui::ProgressBar::new(frac).show_percentage().desired_width(ui.available_width()));
        }
    }

    fn log_view(&mut self, ui: &mut egui::Ui) {
        if self.log.is_empty() {
            return;
        }
        let lang = self.lang;
        egui::ScrollArea::vertical().id_salt("log").stick_to_bottom(true).auto_shrink([false, false]).show(ui, |ui| {
            for line in &self.log {
                match line {
                    Line::Step(m) => {
                        ui.label(RichText::new(format!("• {}", m.text(lang))).small());
                    }
                    Line::Note(m) => {
                        ui.label(RichText::new(format!("! {}", m.text(lang))).small().color(WARN));
                    }
                    Line::Error(e) => {
                        ui.label(RichText::new(e.text(lang)).color(ERROR).strong());
                    }
                    Line::Done(m) => {
                        ui.label(RichText::new(m.text(lang)).color(OK).strong());
                    }
                }
            }
        });
    }
}

/// Opens a folder in the system's file manager.
fn open_folder(dir: &std::path::Path) {
    let program = if cfg!(windows) {
        "explorer"
    } else if cfg!(target_os = "macos") {
        "open"
    } else {
        "xdg-open"
    };
    let _ = std::process::Command::new(program).arg(dir).spawn();
}
