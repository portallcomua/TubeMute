<?php
/**
 * Plugin Name: TubeMute
 * Description: Central user, trial, device and PRO access management for TubeMute Android.
 * Version: 2.4.11
 * Author: UA Server
 */
if (!defined('ABSPATH')) { exit; }

final class TubeMute {
    const VERSION = '2.4.11';
    const DB_VERSION = '2';
    const GITHUB_REPO = 'portallcomua/TubeMute';
    const UPDATE_CACHE = 'tubemute_gh_release_cache';
    const TABLE = 'tubemute_users';
    const DEVICES = 'tubemute_devices';
    const OPT = 'tubemute_settings';
    const CRON = 'tubemute_daily_reminders';

    public static function init() {
        register_activation_hook(__FILE__, [__CLASS__, 'activate']);
        add_action('plugins_loaded', [__CLASS__, 'maybe_upgrade']);
        add_action('rest_api_init', [__CLASS__, 'routes']);
        add_action('admin_menu', [__CLASS__, 'admin_menu']);
        add_action('admin_post_tubemute_check_update', [__CLASS__, 'handle_manual_update_check']);
        add_filter('pre_set_site_transient_update_plugins', [__CLASS__, 'check_plugin_update']);
        add_filter('plugins_api', [__CLASS__, 'plugin_info'], 20, 3);
        add_filter('upgrader_source_selection', [__CLASS__, 'fix_upgrader_source'], 10, 4);
        add_filter('plugin_action_links_' . plugin_basename(__FILE__), [__CLASS__, 'plugin_action_links']);
        add_action(self::CRON, [__CLASS__, 'send_due_reminders']);
        add_action('init', [__CLASS__, 'schedule']);
        add_action('init', [__CLASS__, 'handle_short_download_routes'], 1);
        add_shortcode('tubemute_pro', [__CLASS__, 'shortcode_pro_block']);
        add_shortcode('tubemute_download', [__CLASS__, 'shortcode_download_block']);
    }

    public static function maybe_upgrade() {
        if (get_option('tubemute_db_version') !== self::DB_VERSION) { self::activate(); }
    }

    private static function table($name) { global $wpdb; return $wpdb->prefix . $name; }
    private static function defaults() {
        return [
            'trial_days' => 7,
            'reminder_days' => 3,
            'admin_email' => get_option('admin_email'),
            'payment_url' => '',
            'whitelist_emails' => '',
            'paybox_service_id' => 0,
            'product_name' => 'TubeMute PRO',
            'pro_price_text' => '',
            'webhook_secret' => '',
            'freemius_secret' => '',
            'freemius_product_id' => '',
            'freemius_plan_id' => '',
            'currency_label' => 'PRO',
            'promo_enabled' => 1,
            'promo_use_uapm' => 1,
            'promo_uapm_slug' => 'tubemute-access-api',
            'promo_title' => '',
            'promo_url' => '',
            'promo_cta' => 'Детальніше',
            'tm_pro_enabled' => 1,
            'tm_pro_title' => 'Оформити TubeMute PRO',
            'tm_pro_html' => '<p>Вкажіть при оплаті той самий email, який використовується в додатку на телевізорі або смартфоні. Після оплати доступ активується автоматично.</p>',
            'tm_pro_button_text' => 'Перейти до оплати PRO',
        ];
    }
    private static function settings() { return wp_parse_args(get_option(self::OPT, []), self::defaults()); }

    private static function is_whitelisted_email($email, $settings) {
        $raw = (string)($settings['whitelist_emails'] ?? '');
        if ($raw === '' || !$email) { return false; }
        $raw = preg_replace('/[\x{200B}-\x{200D}\x{FEFF}\x{00A0}]/u', ' ', $raw);
        $items = preg_split('/[\s,;]+/u', strtolower((string)$raw));
        if (!is_array($items)) { return false; }
        $clean = strtolower(trim($email));
        return in_array($clean, $items, true);
    }

    public static function activate() {
        global $wpdb;
        require_once ABSPATH . 'wp-admin/includes/upgrade.php';
        $charset = $wpdb->get_charset_collate();
        $users = self::table(self::TABLE);
        $devices = self::table(self::DEVICES);
        dbDelta("CREATE TABLE $users (
            id bigint(20) unsigned NOT NULL AUTO_INCREMENT,
            email varchar(190) NOT NULL,
            created_at datetime NOT NULL,
            trial_until datetime NOT NULL,
            access_until datetime NULL,
            lifetime tinyint(1) NOT NULL DEFAULT 0,
            status varchar(20) NOT NULL DEFAULT 'active',
            reminder_sent tinyint(1) NOT NULL DEFAULT 0,
            expired_notice_sent tinyint(1) NOT NULL DEFAULT 0,
            source varchar(40) NOT NULL DEFAULT 'trial',
            updated_at datetime NOT NULL,
            PRIMARY KEY  (id),
            UNIQUE KEY email (email),
            KEY status (status)
        ) $charset;");
        dbDelta("CREATE TABLE $devices (
            id bigint(20) unsigned NOT NULL AUTO_INCREMENT,
            user_id bigint(20) unsigned NOT NULL,
            device_hash char(64) NOT NULL,
            first_seen datetime NOT NULL,
            last_seen datetime NOT NULL,
            PRIMARY KEY  (id),
            UNIQUE KEY user_device (user_id,device_hash),
            KEY device_hash (device_hash)
        ) $charset;");
        if (!get_option(self::OPT)) { add_option(self::OPT, self::defaults(), '', false); }
        update_option('tubemute_db_version', self::DB_VERSION);
        if (!wp_next_scheduled(self::CRON)) { wp_schedule_event(time() + HOUR_IN_SECONDS, 'daily', self::CRON); }
    }

    public static function schedule() {
        if (!wp_next_scheduled(self::CRON)) { wp_schedule_event(time() + HOUR_IN_SECONDS, 'daily', self::CRON); }
    }

    public static function routes() {
        register_rest_route('tubemute/v1', '/check', [
            'methods' => 'POST', 'callback' => [__CLASS__, 'check'], 'permission_callback' => '__return_true'
        ]);
        register_rest_route('tubemute/v1', '/webhook', [
            'methods' => 'POST', 'callback' => [__CLASS__, 'webhook'], 'permission_callback' => '__return_true'
        ]);
        register_rest_route('tubemute/v1', '/freemius/webhook', [
            'methods' => 'POST', 'callback' => [__CLASS__, 'freemius_webhook'], 'permission_callback' => '__return_true'
        ]);
    }

    public static function handle_short_download_routes() {
        if (is_admin() || wp_doing_ajax() || wp_doing_cron()) { return; }
        $req_uri = isset($_SERVER['REQUEST_URI']) ? (string)$_SERVER['REQUEST_URI'] : '';
        $req_path = trim((string)parse_url($req_uri, PHP_URL_PATH), '/');
        $home_path = trim((string)parse_url(home_url('/'), PHP_URL_PATH), '/');
        if ($home_path !== '' && strpos($req_path, $home_path . '/') === 0) {
            $req_path = substr($req_path, strlen($home_path) + 1);
        } elseif ($req_path === $home_path) {
            $req_path = '';
        }
        $lower = strtolower($req_path);
        if ($lower !== 'tm' && $lower !== 'tm-apk') { return; }

        $release = self::fetch_latest_github_release(false);
        $version = !empty($release['version']) ? (string)$release['version'] : self::VERSION;
        $fallback_apk = 'https://github.com/' . self::GITHUB_REPO . '/releases/latest/download/TubeMute-latest.apk';
        $apk_url = !empty($release['apk_url']) ? (string)$release['apk_url'] : $fallback_apk;
        $release_url = !empty($release['html_url']) ? (string)$release['html_url'] : ('https://github.com/' . self::GITHUB_REPO . '/releases/latest');

        if ($lower === 'tm-apk' || !empty($_GET['dl'])) {
            nocache_headers();
            wp_redirect($apk_url, 302);
            exit;
        }

        nocache_headers();
        header('Content-Type: text/html; charset=utf-8');
        header('X-Robots-Tag: noindex, nofollow');
        $settings = self::settings();
        $short_dl = home_url('/tm-apk');
        $short_page = home_url('/tm');
        $prefill_email = isset($_GET['email']) ? self::clean_email(wp_unslash($_GET['email'])) : '';
        $pro_html = self::render_tm_pro_card($settings, $prefill_email);
        echo '<!doctype html><html lang="uk"><head><meta charset="utf-8">'
            . '<meta name="viewport" content="width=device-width,initial-scale=1">'
            . '<title>TubeMute v' . esc_html($version) . ' — PRO та Завантаження APK</title>'
            . '<style>'
            . '*{box-sizing:border-box}body{margin:0;background:#0b1220;color:#f8fafc;font-family:-apple-system,BlinkMacSystemFont,"Segoe UI",Roboto,Arial,sans-serif;line-height:1.5;padding:20px}'
            . '.wrap{max-width:740px;margin:0 auto}'
            . '.card{background:#111c33;border:1px solid #243554;border-radius:16px;padding:24px;margin-bottom:18px}'
            . '.card-pro{background:linear-gradient(145deg,#172554,#1e1b4b);border:1px solid #3b82f6}'
            . 'h1{margin:0 0 8px;font-size:28px}h2{margin:0 0 10px;font-size:20px;color:#f1f5f9}'
            . '.sub{color:#cbd5e1;margin:0 0 16px;font-size:15px}'
            . '.price{display:inline-block;background:#0f172a;border:1px solid #38bdf8;color:#7dd3fc;padding:6px 14px;border-radius:999px;font-weight:700;font-size:14px;margin-bottom:14px}'
            . '.btn{display:inline-block;padding:15px 24px;border-radius:12px;font-weight:700;font-size:17px;text-decoration:none;margin:6px 10px 6px 0;border:2px solid transparent}'
            . '.btn-primary{background:#e11d48;color:#fff}.btn-primary:focus,.btn-primary:hover{outline:none;border-color:#fff;background:#be123c}'
            . '.btn-pro{background:#2563eb;color:#fff}.btn-pro:focus,.btn-pro:hover{outline:none;border-color:#fff;background:#1d4ed8}'
            . '.btn-sec{background:#1e293b;color:#f8fafc;border-color:#475569}.btn-sec:focus,.btn-sec:hover{outline:none;border-color:#fff;background:#334155}'
            . '.urlbox{background:#070d18;border:1px dashed #38bdf8;border-radius:10px;padding:12px 16px;font-family:monospace;font-size:19px;color:#38bdf8;margin:10px 0;word-break:break-all}'
            . '.pro-content a{color:#7dd3fc}.pro-content p{color:#e2e8f0;margin:0 0 12px}'
            . 'ol{margin:8px 0 0 20px;padding:0;color:#cbd5e1}li{margin-bottom:8px}'
            . '.warn{background:#2b1d0e;border:1px solid #92400e;color:#fde68a;padding:12px 16px;border-radius:10px;font-size:14px;margin-top:16px}'
            . '.tip{background:#0f291e;border:1px solid #166534;color:#bbf7d0;padding:12px 16px;border-radius:10px;font-size:14px;margin-top:14px}'
            . '</style></head><body><div class="wrap">'
            . $pro_html
            . '<div class="card">'
            . '<h1>TubeMute v' . esc_html($version) . '</h1>'
            . '<p class="sub">Офіційний файл встановлення APK для Android TV, Google TV та смартфона.</p>'
            . '<a class="btn btn-primary" href="' . esc_url($apk_url) . '" autofocus>&#11015; Завантажити TubeMute v' . esc_html($version) . ' (APK)</a>'
            . '<a class="btn btn-sec" href="' . esc_url($release_url) . '" target="_blank">Сторінка релізу GitHub</a>'
            . '<div class="tip"><strong>Зручні оновлення:</strong> Починаючи з версії <code>2.4.11</code>, додаток сам завантажує нові версії всередині TubeMute і відкриває встановлення на телефоні та телевізорі — без браузера, Google Play і сторонніх програм.</div>'
            . '<div class="warn"><strong>Важливо:</strong> Якщо раніше встановлювали тестову збірку (<code>debug</code>) або інший підпис і Android пише «Оновлення неможливо / додаток не встановлено» — спочатку видаліть старий TubeMute, а потім встановіть цей APK. Далі всі релізи оновлюватимуться поверх без видалення.</div>'
            . '</div>'
            . '<div class="card">'
            . '<h2>Спосіб 1: Встановлення на смартфон</h2>'
            . '<ol>'
            . '<li>Натисніть <strong>«Завантажити APK»</strong> вище.</li>'
            . '<li>Відкрийте завантажений файл <code>TubeMute-' . esc_html($version) . '.apk</code>, дозвольте встановлення з браузера та натисніть <strong>«Встановити»</strong>.</li>'
            . '</ol>'
            . '</div>'
            . '<div class="card">'
            . '<h2>Спосіб 2: Перше встановлення на телевізор (USB або браузер ТВ)</h2>'
            . '<ol>'
            . '<li>На комп’ютері або телефоні завантажте APK вище та скопіюйте його на USB-флешку (FAT32).</li>'
            . '<li>Вставте флешку в телевізор, відкрийте файловий менеджер і натисніть на <code>TubeMute-' . esc_html($version) . '.apk</code>.</li>'
            . '<li>Або введіть у браузері ТВ / <em>Downloader</em> коротку адресу:</li>'
            . '</ol>'
            . '<div class="urlbox">' . esc_html(preg_replace('#^https?://#i', '', $short_page)) . '</div>'
            . '<p class="sub" style="margin:0;">Пряме посилання на останній APK: <code>' . esc_html(preg_replace('#^https?://#i', '', $short_dl)) . '</code></p>'
            . '</div></div></body></html>';
        exit;
    }

    private static function render_tm_pro_card($settings, $prefill_email = '') {
        if (empty($settings['tm_pro_enabled'])) { return ''; }
        $title = sanitize_text_field((string)($settings['tm_pro_title'] ?? 'Оформити TubeMute PRO')) ?: 'Оформити TubeMute PRO';
        $price = trim((string)($settings['pro_price_text'] ?? ''));
        $payment_url = esc_url_raw((string)($settings['payment_url'] ?? ''));
        $btn_text = sanitize_text_field((string)($settings['tm_pro_button_text'] ?? 'Перейти до оплати PRO')) ?: 'Перейти до оплати PRO';
        $raw_html = (string)($settings['tm_pro_html'] ?? '');
        $rendered_html = $raw_html !== '' ? do_shortcode(wp_kses_post($raw_html)) : '';
        if ($rendered_html === '' && $payment_url === '') { return ''; }

        $out = '<div class="card card-pro">';
        $out .= '<h2>&#11088; ' . esc_html($title) . '</h2>';
        if ($price !== '') {
            $out .= '<div class="price">' . esc_html($price) . '</div>';
        }
        if ($prefill_email !== '') {
            $out .= '<p class="sub" style="margin-bottom:10px;">Ваш email для активації: <strong>' . esc_html($prefill_email) . '</strong></p>';
        }
        if ($rendered_html !== '') {
            $out .= '<div class="pro-content">' . $rendered_html . '</div>';
        }
        if ($payment_url !== '') {
            $out .= '<p style="margin:12px 0 0;"><a class="btn btn-pro" href="' . esc_url($payment_url) . '" target="_blank" rel="noopener">' . esc_html($btn_text) . '</a></p>';
        }
        $out .= '</div>';
        return $out;
    }

    public static function shortcode_pro_block() {
        return self::render_tm_pro_card(self::settings());
    }

    public static function shortcode_download_block() {
        $release = self::fetch_latest_github_release(false);
        $version = !empty($release['version']) ? (string)$release['version'] : self::VERSION;
        $fallback_apk = 'https://github.com/' . self::GITHUB_REPO . '/releases/latest/download/TubeMute-latest.apk';
        $apk_url = !empty($release['apk_url']) ? (string)$release['apk_url'] : $fallback_apk;
        return '<p><a href="' . esc_url($apk_url) . '" class="button button-primary">Завантажити TubeMute v' . esc_html($version) . ' (APK)</a></p>';
    }

    private static function extract_promo_from_html($html, $default_cta = 'Детальніше') {
        $html = (string)$html;
        if (trim($html) === '') { return null; }
        $url = '';
        $cta = '';
        if (preg_match('/<a\b[^>]*href\s*=\s*(["\'])(.*?)\1[^>]*>(.*?)<\/a>/is', $html, $m)) {
            $url = esc_url_raw(html_entity_decode(trim($m[2]), ENT_QUOTES, 'UTF-8'));
            $cta = trim(preg_replace('/\s+/u', ' ', wp_strip_all_tags($m[3])));
        }
        $clean_html = preg_replace('/<style\b[^>]*>.*?<\/style>/is', ' ', $html);
        $clean_html = preg_replace('/<script\b[^>]*>.*?<\/script>/is', ' ', $clean_html);
        $text = html_entity_decode(wp_strip_all_tags((string)$clean_html), ENT_QUOTES, 'UTF-8');
        $text = trim((string)preg_replace('/\s+/u', ' ', $text));
        if ($cta !== '' && $text !== '' && strpos($text, $cta) !== false && $text !== $cta) {
            $without_cta = trim((string)preg_replace('/\s*' . preg_quote($cta, '/') . '\s*$/u', '', $text));
            if ($without_cta !== '') { $text = $without_cta; }
        }
        if ($text === '') { return null; }
        if (function_exists('mb_substr') && mb_strlen($text, 'UTF-8') > 140) {
            $text = rtrim(mb_substr($text, 0, 137, 'UTF-8')) . '...';
        }
        if ($cta === '') { $cta = $default_cta; }
        return [
            'active' => true,
            'text' => $text,
            'url' => $url,
            'cta' => $cta,
        ];
    }

    private static function resolve_promo_block($settings) {
        $empty = ['active' => false, 'text' => '', 'url' => '', 'cta' => '', 'source' => 'none'];
        if (empty($settings['promo_enabled'])) { return $empty; }
        $default_cta = sanitize_text_field((string)($settings['promo_cta'] ?? 'Детальніше')) ?: 'Детальніше';

        if (!empty($settings['promo_use_uapm']) && function_exists('rest_do_request')) {
            $slugs = array_values(array_unique(array_filter([
                sanitize_key((string)($settings['promo_uapm_slug'] ?? 'tubemute-access-api')),
                'tubemute-access-api',
                'tubemute',
            ])));
            foreach ($slugs as $slug) {
                $req = new WP_REST_Request('GET', '/uapm/v1/ad/' . $slug);
                $resp = rest_do_request($req);
                if ($resp instanceof WP_REST_Response && (int)$resp->get_status() === 200) {
                    $uapm_data = $resp->get_data();
                    $uapm_data = apply_filters('tubemute_uapm_ad_data', $uapm_data, $slug);
                    if (is_array($uapm_data)) {
                        $explicitly_inactive = array_key_exists('active', $uapm_data) && !$uapm_data['active'];
                        if (!$explicitly_inactive) {
                            $title = trim(sanitize_text_field((string)($uapm_data['title'] ?? ($uapm_data['text'] ?? ''))));
                            $url = esc_url_raw((string)($uapm_data['url'] ?? ($uapm_data['link'] ?? '')));
                            $cta = sanitize_text_field((string)($uapm_data['cta'] ?? ($uapm_data['button_text'] ?? $default_cta))) ?: $default_cta;
                            if ($title !== '') {
                                return ['active' => true, 'text' => $title, 'url' => $url, 'cta' => $cta, 'source' => 'uapm'];
                            }
                            if (!empty($uapm_data['html'])) {
                                $parsed = self::extract_promo_from_html($uapm_data['html'], $default_cta);
                                if ($parsed !== null) {
                                    if ($url !== '' && empty($parsed['url'])) { $parsed['url'] = $url; }
                                    $parsed['source'] = 'uapm';
                                    return $parsed;
                                }
                            }
                        }
                    }
                }
            }
        }

        $manual_title = trim(sanitize_text_field((string)($settings['promo_title'] ?? '')));
        if ($manual_title !== '') {
            return [
                'active' => true,
                'text' => $manual_title,
                'url' => esc_url_raw((string)($settings['promo_url'] ?? '')),
                'cta' => $default_cta,
                'source' => 'tubemute',
            ];
        }
        return $empty;
    }

    private static function json_input(WP_REST_Request $request) {
        $data = $request->get_json_params();
        return is_array($data) ? $data : [];
    }

    private static function clean_email($email) {
        $email = strtolower(trim(sanitize_email((string)$email)));
        return is_email($email) ? $email : '';
    }

    private static function now_mysql() { return current_time('mysql', true); }
    private static function date_mysql($timestamp) { return gmdate('Y-m-d H:i:s', (int)$timestamp); }
    private static function timestamp($mysql) { return $mysql ? strtotime($mysql . ' UTC') : 0; }

    private static function get_user($email) {
        global $wpdb;
        return $wpdb->get_row($wpdb->prepare('SELECT * FROM ' . self::table(self::TABLE) . ' WHERE email=%s', $email), ARRAY_A);
    }

    private static function create_user($email) {
        global $wpdb;
        $now = time();
        $settings = self::settings();
        $days = max(1, min(365, (int)$settings['trial_days']));
        $wpdb->insert(self::table(self::TABLE), [
            'email' => $email,
            'created_at' => self::date_mysql($now),
            'trial_until' => self::date_mysql($now + $days * DAY_IN_SECONDS),
            'status' => 'active',
            'source' => 'trial',
            'updated_at' => self::date_mysql($now),
        ]);
        if ($wpdb->insert_id) {
            self::mail_admin('Новий користувач TubeMute', "Зареєстровано нового користувача: $email\nТестовий період: $days днів.");
            return self::get_user($email);
        }
        return self::get_user($email);
    }

    private static function register_device($user_id, $device_id) {
        global $wpdb;
        $hash = hash('sha256', $device_id);
        $table = self::table(self::DEVICES);
        $found = $wpdb->get_var($wpdb->prepare("SELECT id FROM $table WHERE user_id=%d AND device_hash=%s", $user_id, $hash));
        $now = self::now_mysql();
        if ($found) {
            $wpdb->update($table, ['last_seen' => $now], ['id' => (int)$found]);
        } else {
            $wpdb->insert($table, ['user_id' => $user_id, 'device_hash' => $hash, 'first_seen' => $now, 'last_seen' => $now]);
        }
    }

    private static function sync_paybox_license($user) {
        global $wpdb;
        if (!$user || (int)$user['lifetime'] === 1) { return $user; }
        $settings = self::settings();
        $service_id = absint($settings['paybox_service_id']);
        if (!$service_id) { return $user; }
        $table = $wpdb->prefix . 'upb_licenses';
        $exists = $wpdb->get_var($wpdb->prepare('SHOW TABLES LIKE %s', $wpdb->esc_like($table)));
        if ($exists !== $table) { return $user; }
        $license = $wpdb->get_row($wpdb->prepare(
            "SELECT status, expires FROM $table WHERE service_id=%d AND email=%s ORDER BY updated_at DESC, id DESC LIMIT 1",
            $service_id, $user['email']
        ), ARRAY_A);
        if (!$license) { return $user; }
        $expires = (int)$license['expires'];
        if ($license['status'] === 'active' && (!$expires || $expires > time())) {
            $lifetime = !$expires;
            $until = $lifetime ? null : self::date_mysql($expires);
            if ((int)$user['lifetime'] !== ($lifetime ? 1 : 0) || $user['access_until'] !== $until || $user['source'] !== 'ua_pay_box') {
                $wpdb->update(self::table(self::TABLE), [
                    'lifetime' => $lifetime ? 1 : 0,
                    'access_until' => $until,
                    'status' => 'active',
                    'source' => 'ua_pay_box',
                    'updated_at' => self::now_mysql()
                ], ['id' => (int)$user['id']]);
                $user = self::get_user($user['email']);
            }
        } elseif ($user['source'] === 'ua_pay_box') {
            $wpdb->update(self::table(self::TABLE), [
                'lifetime' => 0,
                'access_until' => self::date_mysql(time() - 60),
                'source' => 'ua_pay_box_expired',
                'updated_at' => self::now_mysql()
            ], ['id' => (int)$user['id']]);
            $user = self::get_user($user['email']);
        }
        return $user;
    }

    public static function check(WP_REST_Request $request) {
        $data = self::json_input($request);
        $email = self::clean_email($data['email'] ?? '');
        $device = sanitize_text_field($data['device_id'] ?? '');
        if (!$email || strlen($device) < 8 || strlen($device) > 200) {
            return new WP_Error('invalid_data', 'Enter a valid email and device identifier.', ['status' => 400]);
        }
        $user = self::get_user($email);
        if (!$user) { $user = self::create_user($email); }
        if (!$user) { return new WP_Error('registration_failed', 'Could not register this account.', ['status' => 500]); }
        self::register_device((int)$user['id'], $device);
        $user = self::sync_paybox_license($user);
        $settings = self::settings();
        $payment_url = esc_url_raw($settings['payment_url']);
        $price_text = (string)($settings['pro_price_text'] ?? '');
        $promo = self::resolve_promo_block($settings);
        $now = time();

        if ($user['status'] === 'blocked') {
            return rest_ensure_response(['status' => 'blocked', 'payment_url' => $payment_url, 'price_text' => $price_text, 'plugin_version' => self::VERSION, 'promo' => ['active' => false]]);
        }
        if ((int)$user['lifetime'] === 1 || self::is_whitelisted_email($email, $settings)) {
            return rest_ensure_response(['status' => 'licensed', 'until' => 'LIFETIME', 'payment_url' => $payment_url, 'price_text' => $price_text, 'plugin_version' => self::VERSION, 'promo' => $promo]);
        }
        if (!empty($user['access_until']) && self::timestamp($user['access_until']) > $now) {
            return rest_ensure_response(['status' => 'licensed', 'until' => gmdate('Y-m-d', self::timestamp($user['access_until'])), 'payment_url' => $payment_url, 'price_text' => $price_text, 'plugin_version' => self::VERSION, 'promo' => $promo]);
        }
        $trial_until = self::timestamp($user['trial_until']);
        $remaining = $trial_until - $now;
        if ($remaining > 0) {
            $days = (int)ceil($remaining / DAY_IN_SECONDS);
            $reminder_days = max(0, (int)$settings['reminder_days']);
            $notice = ($days <= $reminder_days);
            if ($notice && !(int)$user['reminder_sent']) {
                self::mail_user($email, 'TubeMute: тестовий період скоро завершиться',
                    "Вітаємо! Ваш тестовий період TubeMute завершиться " . wp_date('d.m.Y', $trial_until) .
                    ". Щоб продовжити користування, відкрийте посилання для придбання PRO: " . $payment_url);
                global $wpdb;
                $wpdb->update(self::table(self::TABLE), ['reminder_sent' => 1, 'updated_at' => self::now_mysql()], ['id' => (int)$user['id']]);
            }
            return rest_ensure_response([
                'status' => 'trial', 'days_left' => $days,
                'trial_until' => gmdate('Y-m-d', $trial_until),
                'show_reminder' => $notice,
                'payment_url' => $payment_url,
                'price_text' => $price_text,
                'plugin_version' => self::VERSION,
                'promo' => $promo,
            ]);
        }
        if (!(int)$user['expired_notice_sent']) {
            self::mail_user($email, 'TubeMute: тестовий період завершився',
                "Ваш тестовий період TubeMute завершився. Придбати PRO можна тут: " . $payment_url);
            global $wpdb;
            $wpdb->update(self::table(self::TABLE), ['expired_notice_sent' => 1, 'updated_at' => self::now_mysql()], ['id' => (int)$user['id']]);
        }
        return rest_ensure_response(['status' => 'expired', 'payment_url' => $payment_url, 'price_text' => $price_text, 'plugin_version' => self::VERSION, 'promo' => $promo]);
    }

    public static function webhook(WP_REST_Request $request) {
        $settings = self::settings();
        $secret = (string)$settings['webhook_secret'];
        $provided = (string)$request->get_header('x-tubemute-secret');
        if (!$secret || !$provided || !hash_equals($secret, $provided)) {
            return new WP_Error('forbidden', 'Invalid webhook authentication.', ['status' => 403]);
        }
        $data = self::json_input($request);
        $email = self::clean_email($data['email'] ?? ($data['user']['email'] ?? ($data['customer']['email'] ?? '')));
        if (!$email) { return new WP_Error('invalid_email', 'Webhook must include the customer email.', ['status' => 400]); }
        $event = strtolower(sanitize_key($data['event'] ?? ($data['type'] ?? ($data['status'] ?? ''))));
        $paid = !empty($data['paid']) || in_array($event, ['payment.completed','payment.succeeded','subscription.active','license.created','license.activated','purchase.completed','active','paid'], true);
        $cancelled = in_array($event, ['subscription.cancelled','subscription.canceled','license.revoked','license.expired','cancelled','canceled','revoked','expired'], true);
        if (!$paid && !$cancelled) {
            return rest_ensure_response(['received' => true, 'updated' => false, 'reason' => 'event_not_entitling_access']);
        }
        global $wpdb;
        $user = self::get_user($email);
        if (!$user) { $user = self::create_user($email); }
        if (!$user) { return new WP_Error('user_not_found', 'Could not create user.', ['status' => 500]); }
        if ($cancelled) {
            $wpdb->update(self::table(self::TABLE), ['access_until' => self::date_mysql(time() - 60), 'lifetime' => 0, 'source' => 'webhook_cancelled', 'updated_at' => self::now_mysql()], ['id' => (int)$user['id']]);
            return rest_ensure_response(['received' => true, 'updated' => true, 'status' => 'cancelled']);
        }
        $lifetime = !empty($data['lifetime']);
        $expires = $data['expires_at'] ?? ($data['license']['expires_at'] ?? '');
        $until = $lifetime ? null : ($expires ? gmdate('Y-m-d H:i:s', is_numeric($expires) ? (int)$expires : strtotime((string)$expires)) : self::date_mysql(time() + 365 * DAY_IN_SECONDS));
        $wpdb->update(self::table(self::TABLE), [
            'access_until' => $until,
            'lifetime' => $lifetime ? 1 : 0,
            'status' => 'active',
            'source' => sanitize_key($data['source'] ?? 'payment_webhook'),
            'updated_at' => self::now_mysql()
        ], ['id' => (int)$user['id']]);
        self::mail_user($email, 'TubeMute PRO активовано', 'Оплату підтверджено. Доступ TubeMute PRO активовано.');
        self::mail_admin('TubeMute: підтверджено оплату', "PRO активовано для $email.");
        return rest_ensure_response(['received' => true, 'updated' => true, 'status' => 'licensed', 'until' => $lifetime ? 'LIFETIME' : $until]);
    }

    public static function freemius_webhook(WP_REST_Request $request) {
        $settings = self::settings();
        $secret = (string)$settings['freemius_secret'];
        $signature = trim((string)$request->get_header('x-signature'));
        $signature = preg_replace('/^sha256=/i', '', $signature);
        $raw = $request->get_body();
        if (!$secret || !$signature || !hash_equals(hash_hmac('sha256', $raw, $secret), $signature)) {
            return new WP_Error('invalid_signature', 'Invalid Freemius webhook signature.', ['status' => 401]);
        }
        $data = json_decode($raw, true);
        if (!is_array($data)) { return new WP_Error('invalid_payload', 'Invalid Freemius JSON payload.', ['status' => 400]); }
        $event_data = isset($data['data']) && is_array($data['data']) ? $data['data'] : $data;
        $product_id = (string)($data['plugin_id'] ?? ($data['plugin']['id'] ?? ''));
        $plan_id = (string)($event_data['plan_id'] ?? ($event_data['plan']['id'] ?? ($event_data['license']['plan_id'] ?? ($data['plan_id'] ?? ''))));
        if (!empty($settings['freemius_product_id']) && $product_id !== (string)$settings['freemius_product_id']) {
            return new WP_Error('wrong_product', 'Freemius product ID does not match.', ['status' => 403]);
        }
        if (!empty($settings['freemius_plan_id']) && $plan_id !== (string)$settings['freemius_plan_id']) {
            return new WP_Error('wrong_plan', 'Freemius plan ID does not match.', ['status' => 403]);
        }
        $event = strtolower((string)($data['type'] ?? ($data['event']['type'] ?? ($data['action'] ?? $request->get_header('x-event')))));
        $license = isset($event_data['license']) && is_array($event_data['license']) ? $event_data['license'] : $event_data;
        $email = self::clean_email($data['user']['email'] ?? ($event_data['user']['email'] ?? ($event_data['email'] ?? ($license['email'] ?? ''))));
        if (!$email) { return new WP_Error('missing_email', 'Freemius event does not contain a customer email.', ['status' => 400]); }
        $expires_value = $license['expiration'] ?? ($license['expiration_date'] ?? ($license['expires_at'] ?? 0));
        $expires = is_numeric($expires_value) ? (int)$expires_value : (is_string($expires_value) ? strtotime($expires_value) : 0);
        $revoked = (strpos($event, 'cancel') !== false || strpos($event, 'delete') !== false ||
            strpos($event, 'expir') !== false || strpos($event, 'refund') !== false ||
            strpos($event, 'deactiv') !== false || strpos($event, 'dispute.lost') !== false ||
            !empty($license['is_cancelled']) || !empty($license['is_deleted']) ||
            ($expires && $expires <= time()));
        $paid_event = (strpos($event, 'license') !== false || strpos($event, 'payment') !== false ||
            strpos($event, 'subscription') !== false || strpos($event, 'purchase') !== false);
        if (!$revoked && !$paid_event) {
            return rest_ensure_response(['received' => true, 'updated' => false, 'reason' => 'event_not_related_to_entitlement']);
        }
        global $wpdb;
        $user = self::get_user($email);
        if (!$user) { $user = self::create_user($email); }
        if (!$user) { return new WP_Error('user_not_found', 'Could not create TubeMute user.', ['status' => 500]); }
        if ($revoked) {
            $wpdb->update(self::table(self::TABLE), [
                'access_until' => self::date_mysql(time() - 60), 'lifetime' => 0,
                'source' => 'freemius_revoked', 'updated_at' => self::now_mysql()
            ], ['id' => (int)$user['id']]);
            return rest_ensure_response(['received' => true, 'status' => 'revoked', 'email' => $email]);
        }
        $until = $expires > time() ? self::date_mysql($expires) : self::date_mysql(time() + 365 * DAY_IN_SECONDS);
        $wpdb->update(self::table(self::TABLE), [
            'access_until' => $until, 'lifetime' => 0, 'status' => 'active',
            'source' => 'freemius', 'updated_at' => self::now_mysql()
        ], ['id' => (int)$user['id']]);
        self::mail_user($email, 'TubeMute PRO активовано', 'Freemius підтвердив покупку. Доступ TubeMute PRO активовано.');
        self::mail_admin('TubeMute: Freemius підтвердив оплату', 'PRO активовано для ' . $email . '.');
        return rest_ensure_response(['received' => true, 'status' => 'licensed', 'email' => $email, 'until' => $until]);
    }

    public static function send_due_reminders() {
        global $wpdb;
        $settings = self::settings();
        $days = max(0, (int)$settings['reminder_days']);
        $limit = self::date_mysql(time() + $days * DAY_IN_SECONDS);
        $users = self::table(self::TABLE);
        $rows = $wpdb->get_results($wpdb->prepare(
            "SELECT * FROM $users WHERE status='active' AND lifetime=0 AND (access_until IS NULL OR access_until<=%s) AND trial_until>%s AND trial_until<=%s AND reminder_sent=0",
            self::date_mysql(time()), self::now_mysql(), $limit
        ), ARRAY_A);
        foreach ($rows as $user) {
            self::mail_user($user['email'], 'TubeMute: тестовий період скоро завершиться',
                'Ваш тестовий період TubeMute завершується ' . wp_date('d.m.Y', self::timestamp($user['trial_until'])) .
                '. Придбати PRO: ' . esc_url_raw($settings['payment_url']));
            $wpdb->update($users, ['reminder_sent' => 1, 'updated_at' => self::now_mysql()], ['id' => (int)$user['id']]);
        }
    }

    private static function mail_user($email, $subject, $message) {
        wp_mail($email, $subject, $message, ['Content-Type: text/plain; charset=UTF-8']);
    }
    private static function mail_admin($subject, $message) {
        $email = sanitize_email(self::settings()['admin_email']);
        if ($email) { wp_mail($email, $subject, $message, ['Content-Type: text/plain; charset=UTF-8']); }
    }

    private static function plugin_slug() {
        $dir = dirname(plugin_basename(__FILE__));
        return ($dir && $dir !== '.') ? $dir : 'tubemute-access-api';
    }

    private static function fetch_latest_github_release($force = false) {
        if (!$force) {
            $cached = get_transient(self::UPDATE_CACHE);
            if (is_array($cached)) { return $cached; }
        }
        $url = 'https://api.github.com/repos/' . self::GITHUB_REPO . '/releases/latest';
        $res = wp_remote_get($url, [
            'timeout' => 8,
            'headers' => [
                'Accept' => 'application/vnd.github+json',
                'User-Agent' => 'WordPress-TubeMute/' . self::VERSION,
            ],
        ]);
        if (is_wp_error($res) || (int)wp_remote_retrieve_response_code($res) !== 200) {
            set_transient(self::UPDATE_CACHE, [], 10 * MINUTE_IN_SECONDS);
            return [];
        }
        $json = json_decode((string)wp_remote_retrieve_body($res), true);
        if (!is_array($json) || empty($json['tag_name'])) {
            set_transient(self::UPDATE_CACHE, [], 10 * MINUTE_IN_SECONDS);
            return [];
        }
        $version = ltrim(trim((string)$json['tag_name']), 'vV');
        $apk_url = '';
        $apk_name = '';
        $fallback_apk_url = '';
        $fallback_apk_name = '';
        $plugin_zip_url = '';
        if (!empty($json['assets']) && is_array($json['assets'])) {
            foreach ($json['assets'] as $asset) {
                $name = (string)($asset['name'] ?? '');
                $dl = (string)($asset['browser_download_url'] ?? '');
                if (!$dl) { continue; }
                $lower = strtolower($name);
                if ($lower === 'tubemute-wp-plugin.zip') {
                    $plugin_zip_url = $dl;
                } elseif (substr($lower, -4) === '.apk') {
                    if ($lower !== 'tubemute-latest.apk' && !$apk_url) {
                        $apk_url = $dl;
                        $apk_name = $name;
                    } elseif (!$fallback_apk_url) {
                        $fallback_apk_url = $dl;
                        $fallback_apk_name = $name;
                    }
                }
            }
        }
        if (!$apk_url && $fallback_apk_url) {
            $apk_url = $fallback_apk_url;
            $apk_name = $fallback_apk_name;
        }
        $data = [
            'version' => $version,
            'html_url' => (string)($json['html_url'] ?? ''),
            'notes' => (string)($json['body'] ?? ''),
            'apk_url' => $apk_url,
            'apk_name' => $apk_name,
            'plugin_zip_url' => $plugin_zip_url,
        ];
        set_transient(self::UPDATE_CACHE, $data, 6 * HOUR_IN_SECONDS);
        return $data;
    }

    public static function check_plugin_update($transient) {
        if (!is_object($transient) || empty($transient->checked)) { return $transient; }
        $release = self::fetch_latest_github_release(false);
        if (empty($release['version'])) { return $transient; }
        $plugin_file = plugin_basename(__FILE__);
        $slug = self::plugin_slug();
        if (version_compare($release['version'], self::VERSION, '>') && !empty($release['plugin_zip_url'])) {
            $transient->response[$plugin_file] = (object)[
                'id' => $plugin_file,
                'slug' => $slug,
                'plugin' => $plugin_file,
                'new_version' => $release['version'],
                'url' => $release['html_url'],
                'package' => $release['plugin_zip_url'],
            ];
        } else {
            $transient->no_update[$plugin_file] = (object)[
                'id' => $plugin_file,
                'slug' => $slug,
                'plugin' => $plugin_file,
                'new_version' => self::VERSION,
                'url' => $release['html_url'],
                'package' => '',
            ];
        }
        return $transient;
    }

    public static function plugin_info($result, $action, $args) {
        if ($action !== 'plugin_information' || empty($args->slug) || $args->slug !== self::plugin_slug()) {
            return $result;
        }
        $release = self::fetch_latest_github_release(false);
        if (empty($release['version'])) { return $result; }
        return (object)[
            'name' => 'TubeMute',
            'slug' => self::plugin_slug(),
            'version' => $release['version'],
            'author' => 'UA Server',
            'homepage' => $release['html_url'],
            'download_link' => $release['plugin_zip_url'],
            'sections' => [
                'description' => 'Центральне керування доступом, тестовим періодом та PRO-ліцензіями для додатку TubeMute.',
                'changelog' => nl2br(esc_html($release['notes'] ?: 'Див. реліз на GitHub.')),
            ],
        ];
    }

    public static function fix_upgrader_source($source, $remote_source, $upgrader, $hook_extra) {
        global $wp_filesystem;
        if (empty($hook_extra['plugin']) || $hook_extra['plugin'] !== plugin_basename(__FILE__)) {
            return $source;
        }
        $expected = dirname(plugin_basename(__FILE__));
        if (!$expected || $expected === '.' || !$wp_filesystem) { return $source; }
        $desired = trailingslashit($remote_source) . $expected;
        if (untrailingslashit($source) === untrailingslashit($desired)) { return $source; }
        if ($wp_filesystem->move($source, $desired, true)) {
            return trailingslashit($desired);
        }
        return $source;
    }

    public static function plugin_action_links($links) {
        $settings_url = admin_url('admin.php?page=tubemute');
        $check_url = wp_nonce_url(admin_url('admin-post.php?action=tubemute_check_update'), 'tubemute_check_update');
        array_unshift(
            $links,
            '<a href="' . esc_url($settings_url) . '">Налаштування</a>',
            '<a href="' . esc_url($check_url) . '">Перевірити оновлення</a>'
        );
        return $links;
    }

    public static function handle_manual_update_check() {
        if (!current_user_can('manage_options')) { wp_die('Forbidden'); }
        check_admin_referer('tubemute_check_update');
        delete_transient(self::UPDATE_CACHE);
        self::fetch_latest_github_release(true);
        delete_site_transient('update_plugins');
        if (function_exists('wp_update_plugins')) {
            wp_update_plugins();
        }
        $redirect = wp_get_referer() ?: admin_url('plugins.php');
        $redirect = add_query_arg('tm_checked', '1', $redirect);
        wp_safe_redirect($redirect);
        exit;
    }

    public static function admin_menu() {
        add_menu_page('TubeMute', 'TubeMute', 'manage_options', 'tubemute', [__CLASS__, 'admin_page'], 'dashicons-video-alt3');
    }

    public static function admin_page() {
        if (!current_user_can('manage_options')) { return; }
        global $wpdb;
        $settings = self::settings();
        $users_table = self::table(self::TABLE);
        if (!empty($_GET['tm_checked'])) {
            echo '<div class="notice notice-info"><p>Перевірку оновлень на GitHub виконано.</p></div>';
        }
        if (isset($_POST['tm_save_settings']) && check_admin_referer('tm_settings')) {
            $settings['trial_days'] = max(1, min(365, absint($_POST['trial_days'] ?? 7)));
            $settings['reminder_days'] = min(30, absint($_POST['reminder_days'] ?? 3));
            $settings['admin_email'] = sanitize_email(wp_unslash($_POST['admin_email'] ?? ''));
            $settings['payment_url'] = esc_url_raw(wp_unslash($_POST['payment_url'] ?? ''));
            $settings['whitelist_emails'] = sanitize_textarea_field(wp_unslash($_POST['whitelist_emails'] ?? ''));
            $settings['paybox_service_id'] = absint($_POST['paybox_service_id'] ?? 0);
            $settings['product_name'] = sanitize_text_field(wp_unslash($_POST['product_name'] ?? 'TubeMute PRO'));
            $settings['pro_price_text'] = sanitize_text_field(wp_unslash($_POST['pro_price_text'] ?? ''));
            $settings['webhook_secret'] = sanitize_text_field(wp_unslash($_POST['webhook_secret'] ?? ''));
            $settings['freemius_secret'] = sanitize_text_field(wp_unslash($_POST['freemius_secret'] ?? ''));
            $settings['freemius_product_id'] = sanitize_text_field(wp_unslash($_POST['freemius_product_id'] ?? ''));
            $settings['freemius_plan_id'] = sanitize_text_field(wp_unslash($_POST['freemius_plan_id'] ?? ''));
            $settings['promo_enabled'] = !empty($_POST['promo_enabled']) ? 1 : 0;
            $settings['promo_use_uapm'] = !empty($_POST['promo_use_uapm']) ? 1 : 0;
            $settings['promo_uapm_slug'] = sanitize_key(wp_unslash($_POST['promo_uapm_slug'] ?? 'tubemute-access-api')) ?: 'tubemute-access-api';
            $settings['promo_title'] = sanitize_text_field(wp_unslash($_POST['promo_title'] ?? ''));
            $settings['promo_url'] = esc_url_raw(wp_unslash($_POST['promo_url'] ?? ''));
            $settings['promo_cta'] = sanitize_text_field(wp_unslash($_POST['promo_cta'] ?? 'Детальніше')) ?: 'Детальніше';
            $settings['tm_pro_enabled'] = !empty($_POST['tm_pro_enabled']) ? 1 : 0;
            $settings['tm_pro_title'] = sanitize_text_field(wp_unslash($_POST['tm_pro_title'] ?? 'Оформити TubeMute PRO')) ?: 'Оформити TubeMute PRO';
            $settings['tm_pro_html'] = wp_kses_post(wp_unslash($_POST['tm_pro_html'] ?? ''));
            $settings['tm_pro_button_text'] = sanitize_text_field(wp_unslash($_POST['tm_pro_button_text'] ?? 'Перейти до оплати PRO')) ?: 'Перейти до оплати PRO';
            update_option(self::OPT, $settings, false);
            echo '<div class="notice notice-success"><p>Налаштування збережено.</p></div>';
        }
        if (isset($_POST['tm_add_user']) && check_admin_referer('tm_add_user')) {
            $email = self::clean_email(wp_unslash($_POST['new_email'] ?? ''));
            if ($email) {
                $user = self::get_user($email);
                if (!$user) { $user = self::create_user($email); }
                if ($user) {
                    $lifetime = !empty($_POST['lifetime']);
                    $days = max(1, min(365, absint($_POST['custom_days'] ?? 7)));
                    $wpdb->update($users_table, [
                        'lifetime' => $lifetime ? 1 : 0,
                        'access_until' => null,
                        'trial_until' => $lifetime ? $user['trial_until'] : self::date_mysql(time() + $days * DAY_IN_SECONDS),
                        'reminder_sent' => 0,
                        'expired_notice_sent' => 0,
                        'status' => 'active', 'source' => 'admin', 'updated_at' => self::now_mysql()
                    ], ['id' => (int)$user['id']]);
                    echo '<div class="notice notice-success"><p>Користувача збережено: ' . esc_html($email) . '</p></div>';
                }
            } else { echo '<div class="notice notice-error"><p>Вкажіть правильний email.</p></div>'; }
        }
        if (isset($_POST['tm_action'], $_POST['user_id']) && check_admin_referer('tm_user_action')) {
            $id = absint($_POST['user_id']);
            $action = sanitize_key($_POST['tm_action']);
            $notice_msg = '';
            if ($action === 'lifetime') {
                $wpdb->update($users_table, ['lifetime'=>1,'access_until'=>null,'status'=>'active','source'=>'admin','updated_at'=>self::now_mysql()], ['id'=>$id]);
                $notice_msg = 'Довічний PRO увімкнено.';
            } elseif ($action === 'revoke') {
                $wpdb->update($users_table, ['lifetime'=>0,'access_until'=>null,'status'=>'active','source'=>'admin_revoked','updated_at'=>self::now_mysql()], ['id'=>$id]);
                $notice_msg = 'PRO-доступ відкликано.';
            } elseif ($action === 'end_trial') {
                $wpdb->update($users_table, ['lifetime'=>0,'access_until'=>null,'trial_until'=>self::date_mysql(time()-60),'status'=>'active','source'=>'admin_trial_ended','updated_at'=>self::now_mysql()], ['id'=>$id]);
                $notice_msg = 'Тестовий період завершено.';
            } elseif ($action === 'block' || $action === 'unblock') {
                $wpdb->update($users_table, ['status'=>$action==='block'?'blocked':'active','updated_at'=>self::now_mysql()], ['id'=>$id]);
                $notice_msg = $action === 'block' ? 'Користувача заблоковано.' : 'Користувача розблоковано.';
            } elseif ($action === 'delete') {
                $wpdb->delete(self::table(self::DEVICES), ['user_id' => $id], ['%d']);
                $wpdb->delete($users_table, ['id' => $id], ['%d']);
                $notice_msg = 'Користувача видалено.';
            }
            if ($notice_msg !== '') {
                echo '<div class="notice notice-success"><p>' . esc_html($notice_msg) . '</p></div>';
            }
        }
        $settings = self::settings();
        $release = self::fetch_latest_github_release(false);
        $check_url = wp_nonce_url(admin_url('admin-post.php?action=tubemute_check_update'), 'tubemute_check_update');
        $rows = $wpdb->get_results("SELECT * FROM $users_table ORDER BY created_at DESC LIMIT 500", ARRAY_A);
        $webhook_url = rest_url('tubemute/v1/webhook');
        echo '<div class="wrap"><h1>TubeMute v' . esc_html(self::VERSION) . ' — керування користувачами</h1>';
        echo '<div class="card" style="max-width:780px;padding:12px 16px;margin:12px 0;">';
        echo '<p style="margin:0 0 8px;"><strong>Версія плагіна:</strong> v' . esc_html(self::VERSION);
        if (!empty($release['version'])) {
            echo ' &middot; <strong>Останній реліз на GitHub:</strong> v' . esc_html($release['version']);
            if (version_compare($release['version'], self::VERSION, '>')) {
                echo ' <span style="color:#d63638;font-weight:600;">(є оновлення!)</span>';
            }
        }
        echo '</p><p style="margin:0;display:flex;gap:8px;flex-wrap:wrap;">';
        echo '<a class="button button-secondary" href="' . esc_url($check_url) . '">Перевірити оновлення на GitHub</a> ';
        if (!empty($release['plugin_zip_url'])) {
            echo '<a class="button button-primary" href="' . esc_url(admin_url('plugins.php')) . '">Оновити в розділі Плагіни</a> ';
            echo '<a class="button" href="' . esc_url($release['plugin_zip_url']) . '" target="_blank">Завантажити ZIP плагіна</a> ';
        }
        if (!empty($release['apk_url'])) {
            echo '<a class="button" href="' . esc_url($release['apk_url']) . '" target="_blank">Завантажити ' . esc_html($release['apk_name'] ?: 'APK') . '</a>';
        }
        echo '</p>';
        $promo_preview = self::resolve_promo_block($settings);
        $short_tm_url = home_url('/tm');
        $short_apk_url = home_url('/tm-apk');
        echo '<p style="margin:10px 0 0;font-size:13px;color:#334155;">'
            . '<strong>Зручна сторінка завантаження (ТВ-браузер / USB):</strong> <a href="' . esc_url($short_tm_url) . '" target="_blank"><code>' . esc_html($short_tm_url) . '</code></a>'
            . ' &middot; <strong>Прямий редірект на APK (Downloader):</strong> <code>' . esc_html($short_apk_url) . '</code></p>';
        echo '</div>';
        echo '<h2>Налаштування</h2><form method="post">';
        wp_nonce_field('tm_settings');
        echo '<table class="form-table"><tr><th>Тестовий період, днів</th><td><input type="number" min="1" max="365" name="trial_days" value="'.esc_attr($settings['trial_days']).'"></td></tr>';
        echo '<tr><th>Нагадувати за, днів</th><td><input type="number" min="0" max="30" name="reminder_days" value="'.esc_attr($settings['reminder_days']).'"></td></tr>';
        echo '<tr><th>Email адміністратора</th><td><input type="email" class="regular-text" name="admin_email" value="'.esc_attr($settings['admin_email']).'"></td></tr>';
        echo '<tr><th>Посилання на оплату PRO (UA Pay Box)</th><td><input type="url" class="large-text" name="payment_url" value="'.esc_attr($settings['payment_url']).'"></td></tr>';
        echo '<tr><th>Білий список email (довічний PRO)</th><td><textarea name="whitelist_emails" rows="4" class="large-text" placeholder="user@gmail.com">'.esc_textarea($settings['whitelist_emails']).'</textarea><p class="description">По одному email в рядок або через кому. Ці адреси завжди отримують довічний доступ PRO.</p></td></tr>';
        echo '<tr><th>ID проєкту UA Pay Box</th><td><input type="number" min="1" name="paybox_service_id" value="'.esc_attr($settings['paybox_service_id']).'"><p class="description">TubeMute автоматично перевіряє таблицю ліцензій UA Pay Box у цій самій базі WordPress. Код UA Pay Box змінювати не потрібно.</p></td></tr>';
        echo '<tr><th>Назва продукту</th><td><input type="text" class="regular-text" name="product_name" value="'.esc_attr($settings['product_name']).'"></td></tr>';
        echo '<tr><th>Вартість PRO (текст для додатку)</th><td><input type="text" class="regular-text" name="pro_price_text" value="'.esc_attr($settings['pro_price_text']).'" placeholder="напр. 199 грн / рік або $4.99"><p class="description">Відображається в діалозі «Придбати PRO» в додатку (можна вказати тариф з UA Pay Box або Freemius).</p></td></tr>';
        echo '<tr><th>Секрет webhook</th><td><input type="password" class="regular-text" name="webhook_secret" value="'.esc_attr($settings['webhook_secret']).'" autocomplete="new-password"><p class="description">Для власного платіжного webhook із заголовком X-TubeMute-Secret.</p></td></tr>';
        echo '<tr><th>Freemius Secret Key</th><td><input type="password" class="regular-text" name="freemius_secret" value="'.esc_attr($settings['freemius_secret']).'" autocomplete="new-password"></td></tr>';
        echo '<tr><th>Freemius Product ID</th><td><input type="text" name="freemius_product_id" value="'.esc_attr($settings['freemius_product_id']).'"></td></tr>';
        echo '<tr><th>Freemius Plan ID (необов’язково)</th><td><input type="text" name="freemius_plan_id" value="'.esc_attr($settings['freemius_plan_id']).'"></td></tr>';
        echo '<tr><th colspan="2"><h3 style="margin:8px 0 0;">Рекламний / промо-блок у додатку (UA Project Manager)</h3></th></tr>';
        echo '<tr><th>Показувати промо-блок</th><td><label><input type="checkbox" name="promo_enabled" value="1" '.checked(1, (int)$settings['promo_enabled'], false).'> Увімкнути передачу промо-блоку в додаток</label></td></tr>';
        echo '<tr><th>UA Project Manager</th><td><label><input type="checkbox" name="promo_use_uapm" value="1" '.checked(1, (int)$settings['promo_use_uapm'], false).'> Автоматично підтягувати рекламний блок із <code>/wp-json/uapm/v1/ad/{slug}</code></label><p class="description">Slug проєкту: <input type="text" name="promo_uapm_slug" value="'.esc_attr($settings['promo_uapm_slug']).'" style="width:220px"> (за замовчуванням <code>tubemute-access-api</code>).</p></td></tr>';
        echo '<tr><th>Резервний текст банера</th><td><input type="text" class="large-text" name="promo_title" value="'.esc_attr($settings['promo_title']).'" placeholder="Використовується, якщо в UA Project Manager реклама вимкнена"></td></tr>';
        echo '<tr><th>Резервне посилання</th><td><input type="url" class="large-text" name="promo_url" value="'.esc_attr($settings['promo_url']).'" placeholder="https://uaserver.pp.ua/..."></td></tr>';
        echo '<tr><th>Текст кнопки</th><td><input type="text" class="regular-text" name="promo_cta" value="'.esc_attr($settings['promo_cta']).'">';
        if (!empty($promo_preview['active'])) {
            echo '<p class="description" style="color:#15803d;"><strong>Зараз активно (' . esc_html($promo_preview['source']) . '):</strong> ' . esc_html($promo_preview['text']) . ($promo_preview['url'] ? ' — ' . esc_html($promo_preview['url']) : '') . '</p>';
        } else {
            echo '<p class="description">Зараз промо-блок вимкнено або в UA Project Manager (<code>tubemute-access-api</code>) порожньо.</p>';
        }
        echo '</td></tr>';
        echo '<tr><th colspan="2"><h3 style="margin:8px 0 0;">Сторінка ' . esc_html($short_tm_url) . ' — блок оплати PRO</h3><p class="description" style="font-weight:normal;margin:4px 0 0;">Ця сторінка створюється плагіном автоматично (її немає в розділі «Сторінки» WordPress) і редагується прямо тут. За потреби на будь-якій звичайній сторінці також можна вставити шорткоди <code>[tubemute_pro]</code> і <code>[tubemute_download]</code>.</p></th></tr>';
        echo '<tr><th>Показувати блок PRO на /tm</th><td><label><input type="checkbox" name="tm_pro_enabled" value="1" '.checked(1, (int)$settings['tm_pro_enabled'], false).'> Виводити картку оплати TubeMute PRO на початку сторінки <code>/tm</code></label></td></tr>';
        echo '<tr><th>Заголовок блоку PRO</th><td><input type="text" class="regular-text" name="tm_pro_title" value="'.esc_attr($settings['tm_pro_title']).'"></td></tr>';
        echo '<tr><th>Текст кнопки оплати</th><td><input type="text" class="regular-text" name="tm_pro_button_text" value="'.esc_attr($settings['tm_pro_button_text']).'"><p class="description">Кнопка автоматично веде на поле «Посилання на оплату PRO (UA Pay Box)» вище.</p></td></tr>';
        echo '<tr><th>Вміст / HTML або шорткод блоку оплати</th><td><textarea name="tm_pro_html" rows="6" class="large-text code">'.esc_textarea($settings['tm_pro_html']).'</textarea><p class="description">Можна вставити текст, HTML-блок або шорткод платіжного плагіна (наприклад, UA Pay Box чи іншої форми оплати).</p></td></tr>';
        echo '</table>';
        submit_button('Зберегти налаштування', 'primary', 'tm_save_settings');
        echo '</form><p><strong>Webhook URL:</strong> <code>'.esc_html($webhook_url).'</code></p>';
        echo '<hr><h2>Додати або змінити користувача</h2><form method="post">';
        wp_nonce_field('tm_add_user');
        echo '<input type="email" name="new_email" required placeholder="user@gmail.com" class="regular-text"> ';
        echo '<label><input type="checkbox" name="lifetime" value="1"> Довічний доступ</label> ';
        echo '<label>Тестових днів: <input type="number" name="custom_days" value="7" min="1" max="365" style="width:90px"></label> ';
        submit_button('Зберегти користувача', 'secondary', 'tm_add_user', false);
        echo '</form><hr><h2>Користувачі (останні 500)</h2>';
        echo '<table class="widefat striped"><thead><tr><th>Email</th><th>Реєстрація</th><th>Тест до</th><th>PRO до</th><th>Статус</th><th>Дії</th></tr></thead><tbody>';
        if (!$rows) { echo '<tr><td colspan="6">Поки немає користувачів.</td></tr>'; }
        foreach ($rows as $u) {
            $is_wl = self::is_whitelisted_email($u['email'], $settings);
            $has_lifetime = ((int)$u['lifetime'] === 1);
            $has_paid_pro = !empty($u['access_until']) && self::timestamp($u['access_until']) > time();
            $has_trial = self::timestamp($u['trial_until']) > time();
            $status = $u['status'] === 'blocked'
                ? 'Заблоковано'
                : ($has_lifetime
                    ? 'Довічний PRO'
                    : ($is_wl
                        ? 'Довічний PRO (білий список)'
                        : ($has_paid_pro ? 'PRO' : ($has_trial ? 'Тест' : 'Тест завершено'))));
            $pro_until = ($has_lifetime || $is_wl) ? 'Довічно' : ($has_paid_pro ? $u['access_until'] : '—');
            $email_attr = esc_attr($u['email']);
            echo '<tr><td>'.esc_html($u['email']).'</td><td>'.esc_html($u['created_at']).'</td><td>'.esc_html($u['trial_until']).'</td><td>'.esc_html($pro_until).'</td><td>'.esc_html($status).'</td><td><form method="post" style="display:flex;gap:5px;flex-wrap:wrap;align-items:center">';
            wp_nonce_field('tm_user_action');
            echo '<input type="hidden" name="user_id" value="'.(int)$u['id'].'">';
            if (!$has_lifetime) {
                echo '<button class="button button-primary" name="tm_action" value="lifetime">Довічно</button>';
            }
            if ($has_lifetime || $has_paid_pro) {
                echo '<button class="button" name="tm_action" value="revoke">Відкликати PRO</button>';
            } elseif ($has_trial && $u['status'] !== 'blocked') {
                echo '<button class="button" name="tm_action" value="end_trial">Завершити тест</button>';
            }
            echo '<button class="button" name="tm_action" value="'.($u['status']==='blocked'?'unblock':'block').'">'.($u['status']==='blocked'?'Розблокувати':'Блокувати').'</button>';
            echo '<button class="button button-link-delete" name="tm_action" value="delete" data-email="'.$email_attr.'" onclick="return confirm(\'Видалити користувача \' + this.getAttribute(\'data-email\') + \'?\');">Видалити</button>';
            echo '</form></td></tr>';
        }
        echo '</tbody></table></div>';
    }
}
TubeMute::init();
