//! `miracle-hub` (Sacerdos Miraculi; `miracle-installer` before 1.54): the window, or with
//! arguments, the same steps without one.
#![cfg_attr(all(windows, feature = "gui"), windows_subsystem = "windows")]

#[cfg(feature = "gui")]
mod gui;
mod headless;
#[cfg(feature = "gui")]
mod raster;

fn main() {
    let args: Vec<String> = std::env::args().skip(1).collect();
    let gui_args = args.iter().all(|a| a.starts_with("--lang"));
    #[cfg(feature = "gui")]
    if gui_args {
        let lang = args.iter().find_map(|a| a.strip_prefix("--lang=")).and_then(miracle_installer::Lang::from_tag);
        if let Err(e) = gui::run(lang) {
            attach_console();
            eprintln!("The window couldn't open ({e}). Use it from a terminal: miracle-hub --help");
            std::process::exit(1);
        }
        return;
    }
    let _ = gui_args;
    attach_console();
    std::process::exit(headless::run(args));
}

/// A GUI program on Windows has no console: borrow the one it was started from, so the headless
/// mode's output shows up there. Handles it was given (`> file`, a pipe) are kept; only missing
/// ones are pointed at that console, since attaching alone doesn't give a GUI program its handles.
fn attach_console() {
    #[cfg(windows)]
    unsafe {
        use windows_sys::Win32::Foundation::{GENERIC_READ, GENERIC_WRITE, HANDLE, INVALID_HANDLE_VALUE};
        use windows_sys::Win32::Storage::FileSystem::{CreateFileW, FILE_SHARE_READ, FILE_SHARE_WRITE, OPEN_EXISTING};
        use windows_sys::Win32::System::Console::{
            AttachConsole, GetStdHandle, SetStdHandle, ATTACH_PARENT_PROCESS, STD_ERROR_HANDLE, STD_OUTPUT_HANDLE,
        };
        let missing = |h: HANDLE| h.is_null() || h == INVALID_HANDLE_VALUE;
        let (out, err) = (GetStdHandle(STD_OUTPUT_HANDLE), GetStdHandle(STD_ERROR_HANDLE));
        if !missing(out) && !missing(err) {
            return;
        }
        if AttachConsole(ATTACH_PARENT_PROCESS) == 0 {
            return;
        }
        let name: Vec<u16> = "CONOUT$\0".encode_utf16().collect();
        let con = CreateFileW(
            name.as_ptr(),
            GENERIC_READ | GENERIC_WRITE,
            FILE_SHARE_READ | FILE_SHARE_WRITE,
            std::ptr::null(),
            OPEN_EXISTING,
            0,
            std::ptr::null_mut(),
        );
        if missing(con) {
            return;
        }
        if missing(out) {
            SetStdHandle(STD_OUTPUT_HANDLE, con);
        }
        if missing(err) {
            SetStdHandle(STD_ERROR_HANDLE, con);
        }
        // cmd already printed its prompt; start on a fresh line under it
        if missing(out) {
            println!();
        }
    }
}
