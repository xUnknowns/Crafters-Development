//! Behaviour of the merger, expressed against real fragments of the satellite configs.

use super::*;

const DEFAULTS: &str = "\
# File header that belongs to the document, not to a key.
database:
  # Where the server lives.
  host: localhost
  # Port of the MySQL server.
  port: 3306
  mysql:
    # Credentials.
    username: root
    password: ''

# Feature switches.
features:
  # Turns the dashboards on.
  dashboards: true
";

#[test]
fn adds_a_missing_nested_key_next_to_its_siblings() {
    let user = "\
# My own header.
database:
  host: db.local

features:
  dashboards: false
";

    let outcome = merge(DEFAULTS, user);

    assert_eq!(
        vec!["database.port".to_owned(), "database.mysql".to_owned()],
        outcome.added
    );
    assert!(
        outcome.text.contains("  host: db.local"),
        "the user value survives"
    );
    assert!(outcome
        .text
        .contains("  # Port of the MySQL server.\n  port: 3306"));
    assert!(
        outcome
            .text
            .contains("  host: db.local\n  # Port of the MySQL server.\n  port: 3306"),
        "the new key lands under its own section, not at the end of the file"
    );
}

#[test]
fn inserts_a_whole_missing_section_with_its_comment_header() {
    let user = "\
database:
  host: db.local
  port: 3307
  mysql:
    username: staff
    password: secret
";

    let outcome = merge(DEFAULTS, user);

    assert_eq!(vec!["features".to_owned()], outcome.added);
    assert!(outcome.text.contains(
        "# Feature switches.\nfeatures:\n  # Turns the dashboards on.\n  dashboards: true"
    ));
}

#[test]
fn never_overwrites_a_user_value_or_a_user_comment() {
    let user = "\
database:
  # El host de produccion, no lo cambies.
  host: prod.db
  port: 3308
  mysql:
    username: prod
    password: hunter2

features:
  dashboards: false
";

    let outcome = merge(DEFAULTS, user);

    assert!(!outcome.changed(), "the file already had every key");
    assert_eq!(user, outcome.text);
}

#[test]
fn the_merge_is_a_fixed_point() {
    let user = "database:\n  host: db.local\n";

    let once = merge(DEFAULTS, user);
    let twice = merge(DEFAULTS, &once.text);

    assert!(once.changed());
    assert!(twice.added.is_empty(), "nothing is added twice");
    assert_eq!(once.text, twice.text);
}

#[test]
fn a_missing_key_opens_its_parent_section_instead_of_being_dropped() {
    let defaults = "a:\n  b:\n    c: 1\n";
    let user = "# mine\n";

    let outcome = merge(defaults, user);

    assert_eq!(vec!["a".to_owned()], outcome.added);
    assert!(outcome.text.contains("a:\n  b:\n    c: 1"));
    assert!(
        outcome.text.starts_with("# mine"),
        "the user header keeps the first line"
    );
}

#[test]
fn a_section_the_user_turned_into_a_scalar_is_respected() {
    let defaults = "database:\n  host: localhost\n";
    let user = "database: false\n";

    let outcome = merge(defaults, user);

    assert!(
        !outcome.changed(),
        "the operator disabled the whole section on purpose"
    );
    assert_eq!(user, outcome.text);
}

#[test]
fn a_new_key_is_indented_like_the_user_siblings() {
    let defaults = "database:\n  host: localhost\n  # the port\n  port: 3306\n";
    let user = "database:\n    host: db.local\n";

    let outcome = merge(defaults, user);

    assert_eq!(vec!["database.port".to_owned()], outcome.added);
    assert!(
        outcome.text.contains("    # the port\n    port: 3306"),
        "got:\n{}",
        outcome.text
    );
}

#[test]
fn lists_are_copied_verbatim_and_never_rewritten() {
    let user = "\
watched:
  - DIAMOND_ORE
  - ANCIENT_DEBRIS
";
    let defaults = "\
watched:
  - DIAMOND_ORE
";

    let outcome = merge(defaults, user);

    assert!(!outcome.changed());
    assert_eq!(user, outcome.text);
}

#[test]
fn crlf_files_keep_their_line_endings() {
    let user = "database:\r\n  host: db.local\r\n";

    let outcome = merge(DEFAULTS, user);

    assert!(outcome.changed());
    assert!(
        outcome.text.contains("\r\n"),
        "the file stays a CRLF document"
    );
    assert!(
        !outcome.text.contains("\n\n"),
        "no LF leaked between CRLF lines"
    );
}

#[test]
fn the_file_entry_point_creates_a_backup_before_rewriting() {
    let directory = std::env::temp_dir().join(format!("gate-yaml-{}", std::process::id()));
    let _ = std::fs::remove_dir_all(&directory);
    std::fs::create_dir_all(&directory).expect("temp dir");
    let path = directory.join("config.yml");
    std::fs::write(&path, "database:\n  host: db.local\n").expect("seed");

    let outcome = merge_file(&path, DEFAULTS).expect("merge");

    assert!(outcome.changed());
    let backup = std::fs::read_to_string(backup_path(&path)).expect("backup");
    assert_eq!(
        "database:\n  host: db.local\n", backup,
        "the backup holds the previous bytes"
    );
    let merged = std::fs::read_to_string(&path).expect("merged");
    assert!(merged.contains("port: 3306"));

    let again = merge_file(&path, DEFAULTS).expect("second merge");
    assert!(!again.changed(), "a second run finds nothing to add");

    let _ = std::fs::remove_dir_all(&directory);
}
