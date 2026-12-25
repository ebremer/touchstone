<?php

/**
 * @file
 * Installs the site at the first start, in the database settings.php names.
 *
 * Drupal's own "dr install" makes only sites on SQLite. Does nothing when the
 * site is installed. An install that was interrupted is started again, in an
 * emptied database; any other database that is not empty is left as it is.
 */

declare(strict_types=1);

$root = '/opt/drupal/web';
$databases = $settings = [];
require $root . '/sites/default/settings.php';
$db = $databases['default']['default'];
// There from the start of an install until it is finished.
$marker = '/data/installing';
$pdo = new PDO("mysql:host={$db['host']};port={$db['port']};dbname={$db['database']}", $db['username'], $db['password']);
if ($pdo->query('SHOW TABLES')->fetch() !== FALSE) {
  $task = FALSE;
  if ($pdo->query("SHOW TABLES LIKE 'key_value'")->fetch() !== FALSE) {
    $task = $pdo->query("SELECT value FROM key_value WHERE collection = 'state' AND name = 'install_task'")->fetchColumn();
  }
  if ($task === serialize('done')) {
    @unlink($marker);
    exit(0);
  }
  if (is_file($marker)) {
    echo "an install was interrupted; starting it again\n";
    $pdo->exec('SET FOREIGN_KEY_CHECKS = 0');
    foreach ($pdo->query("SHOW FULL TABLES WHERE Table_type = 'BASE TABLE'")->fetchAll(PDO::FETCH_COLUMN) as $table) {
      $pdo->exec("DROP TABLE `$table`");
    }
  }
  else {
    fwrite(STDERR, "the database {$db['database']} at {$db['host']} is not empty, and holds no finished Drupal site: remove its volume to start again\n");
    exit(1);
  }
}

echo "installing Drupal\n";
touch($marker);
chdir($root);
$autoloader = require 'autoload.php';
require_once 'core/includes/install.core.inc';
$password = bin2hex(random_bytes(16));
install_drupal($autoloader, [
  'interactive' => FALSE,
  'site_path' => 'sites/default',
  'parameters' => ['profile' => 'minimal', 'langcode' => 'en'],
  'forms' => [
    'install_configure_form' => [
      'site_name' => 'lws-drupal',
      'site_mail' => 'admin@example.com',
      'account' => [
        'name' => 'admin',
        'mail' => 'admin@example.com',
        'pass' => ['pass1' => $password, 'pass2' => $password],
      ],
      // NULL, not FALSE, clears a checkbox of a form submitted by a program.
      'enable_update_status_module' => NULL,
      'enable_update_status_emails' => NULL,
    ],
  ],
]);
unlink($marker);
