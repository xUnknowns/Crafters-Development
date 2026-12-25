mod cache;
mod commands;
mod models;
mod profiles;
mod state;
mod ws;

use tauri::Manager;

use state::AppState;

#[cfg_attr(mobile, tauri::mobile_entry_point)]
pub fn run() {
    tauri::Builder::default()
        .setup(|app| {
            app.manage(AppState::default());
            Ok(())
        })
        .invoke_handler(tauri::generate_handler![
            commands::connect_server,
            commands::disconnect_server,
            commands::send_admin_action,
            commands::get_session,
            commands::get_cached_avatar,
            commands::load_profiles,
            commands::save_profiles,
        ])
        .run(tauri::generate_context!())
        .expect("failed to start CraftersSentinel Desktop");
}
