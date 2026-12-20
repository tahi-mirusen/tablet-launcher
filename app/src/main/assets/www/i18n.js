/* SevTabOS i18n — ja/en/zh/ko/ru */
const I18N_LANGS = ["ja","en","zh","ko","ru"];
const I18N_NAMES = {ja:"日本語",en:"English",zh:"中文（简体）",ko:"한국어",ru:"Русский"};
const I18N_LOCALE = {ja:"ja-JP",en:"en-US",zh:"zh-CN",ko:"ko-KR",ru:"ru-RU"};

/* Intl.supportedValuesOf 未対応の古いWebView用フォールバック */
const I18N_TZ_FALLBACK = ["Asia/Tokyo","Asia/Seoul","Asia/Shanghai","Asia/Hong_Kong","Asia/Taipei","Asia/Singapore","Asia/Bangkok","Asia/Jakarta","Asia/Manila","Asia/Kolkata","Asia/Dubai","Asia/Riyadh","Asia/Tehran","Asia/Jerusalem","Asia/Karachi","Asia/Dhaka","Asia/Yangon","Asia/Vientiane","Asia/Phnom_Penh","Asia/Ulaanbaatar","Asia/Almaty","Asia/Tashkent","Asia/Bishkek","Asia/Dushanbe","Asia/Ashgabat","Asia/Kabul","Asia/Yekaterinburg","Asia/Omsk","Asia/Novosibirsk","Asia/Krasnoyarsk","Asia/Irkutsk","Asia/Yakutsk","Asia/Vladivostok","Asia/Magadan","Asia/Kamchatka","Asia/Anadyr","Asia/Barnaul","Asia/Tomsk","Asia/Chita","Asia/Sakhalin","Asia/Ust-Nera","Asia/Khandyga","Asia/Novokuznetsk","Asia/Oral","Asia/Qostanay","Asia/Aqtobe","Asia/Aqtau","Asia/Atyrau","Europe/London","Europe/Dublin","Europe/Lisbon","Europe/Paris","Europe/Berlin","Europe/Madrid","Europe/Rome","Europe/Amsterdam","Europe/Brussels","Europe/Vienna","Europe/Zurich","Europe/Stockholm","Europe/Oslo","Europe/Copenhagen","Europe/Helsinki","Europe/Warsaw","Europe/Prague","Europe/Budapest","Europe/Bucharest","Europe/Sofia","Europe/Athens","Europe/Istanbul","Europe/Moscow","Europe/Kiev","Europe/Minsk","Europe/Helsinki","Europe/Riga","Europe/Vilnius","Europe/Tallinn","Europe/Chisinau","Europe/Sarajevo","Europe/Belgrade","Europe/Zagreb","Europe/Ljubljana","Europe/Bratislava","Europe/Luxembourg","Europe/Monaco","Europe/Andorra","Europe/Vatican","Europe/San_Marino","Europe/Gibraltar","Atlantic/Azores","Atlantic/Madeira","Atlantic/Canary","Africa/Casablanca","Africa/Algiers","Africa/Tunis","Africa/Tripoli","Africa/Cairo","Africa/Windhoek","Africa/Gaborone","Africa/Lusaka","Africa/Harare","Africa/Johannesburg","Africa/Maseru","Africa/Mbabane","Africa/Lagos","Africa/Nairobi","Africa/Addis_Ababa","Africa/Dar_es_Salaam","Africa/Kampala","Africa/Kigali","Africa/Bujumbura","Africa/Khartoum","Africa/Asmara","Africa/Djibouti","Africa/Mogadishu","Africa/Antananarivo","Africa/Maputo","Africa/Luanda","Africa/Kinshasa","Africa/Brazzaville","Africa/Lagos","Africa/Accra","Africa/Dakar","Africa/Bamako","Africa/Conakry","Africa/Freetown","Africa/Monrovia","Africa/Abidjan","Africa/Ouagadougou","Africa/Niamey","Africa/Nouakchott","Africa/Timbuktu","Africa/Sao_Tome","America/New_York","America/Chicago","America/Denver","America/Phoenix","America/Los_Angeles","America/Anchorage","America/Honolulu","America/Toronto","America/Vancouver","America/Mexico_City","America/Guatemala","America/Belize","America/El_Salvador","America/Tegucigalpa","America/Managua","America/Costa_Rica","America/Panama","America/Bogota","America/Lima","America/Quito","America/Caracas","America/La_Paz","America/Santiago","America/Buenos_Aires","America/Montevideo","America/Sao_Paulo","America/Rio_Branco","America/Manaus","America/Cuiaba","America/Campo_Grande","America/Porto_Velho","America/Boa_Vista","America/Belem","America/Fortaleza","America/Maceio","America/Recife","America/Bahia","America/Araguaina","America/Santarem","America/Cayenne","America/Paramaribo","America/Guyana","America/Asuncion","America/Havana","America/Jamaica","America/Port-au-Prince","America/Santo_Domingo","America/Puerto_Rico","America/St_Kitts","America/Anguilla","America/Antigua","America/Barbados","America/Marigot","America/Montserrat","America/Kralendijk","America/Lower_Princes","America/Willemstad","America/Curacao","America/Aruba","Pacific/Auckland","Pacific/Fiji","Pacific/Tongatapu","Pacific/Samoa","Pacific/Tahiti","Pacific/Marquesas","Pacific/Gambier","Pacific/Port_Moresby","Pacific/Guadalcanal","Pacific/Efate","Pacific/Noumea","Pacific/Pohnpei","Pacific/Guam","Pacific/Saipan","Pacific/Palau","Pacific/Kosrae","Pacific/Kwajalein","Pacific/Majuro","Pacific/Tarawa","Pacific/Kiritimati","Pacific/Enderbury","Pacific/Funafuti","Pacific/Midway","Pacific/Wake","Indian/Maldives","Indian/Mauritius","Indian/Reunion","Indian/Mayotte","Indian/Comoro","Indian/Antananarivo","Indian/Cocos","Indian/Christmas","Australia/Sydney","Australia/Melbourne","Australia/Brisbane","Australia/Perth","Australia/Adelaide","Australia/Darwin","Australia/Hobart","Australia/Lord_Howe","Australia/Broken_Hill","Australia/Eucla","Australia/Lindeman","Pacific/Norfolk","Pacific/Chatham","America/St_Johns","America/Halifax","America/Glace_Bay","America/Moncton","America/Goose_Bay","America/Blanc-Sablon","America/Atikokan","America/Rainy_River","America/Rankin_Inlet","America/Resolute","America/Coral_Harbour","America/Creston","America/Dawson","America/Whitehorse","America/Dawson_Creek","America/Fort_Nelson","America/Inuvik","America/Cambridge_Bay","America/Iqaluit","America/Pangnirtung","America/Atka","America/Nome","America/Adak","America/Juneau","America/Sitka","America/Yakutat","America/Metlakatla","America/Anchorage","America/Nome","America/Metlakatla","America/Yakutat","America/Sitka","America/Juneau","America/Adak","America/Atka","America/Nome","America/Metlakatla","America/Yakutat","America/Sitka","America/Juneau","America/Adak","America/Atka"];

/* 全タイムゾーン一覧（対応APIが無い環境用。重複は除去して返す） */
function tzZones(){
  if(typeof Intl!=="undefined" && Intl.supportedValuesOf){
    try{ return Intl.supportedValuesOf("timeZone"); }catch(e){}
  }
  return [...new Set(I18N_TZ_FALLBACK)].sort();
}

const STR = {
/* ===== window titles ===== */
"ファイル エクスプローラー":["File Explorer","文件资源管理器","파일 탐색기","Проводник"],
"エディタ":["Editor","编辑器","편집기","Редактор"],
"共有メモ":["Shared Memo","共享记事","공유 메모","Общие заметки"],
"アプリ":["Apps","应用","앱","Приложения"],
"画面（リモート）":["Screen (Remote)","屏幕（远程）","화면(원격)","Экран (удалённо)"],
"リモートデスクトップ":["Remote Desktop","远程桌面","원격 데스크톱","Удалённый рабочий стол"],
"Linux GUI":["Linux GUI","Linux GUI","Linux GUI","Linux GUI"],
"タスク マネージャー":["Task Manager","任务管理器","작업 관리자","Диспетчер задач"],
"テキスト受信":["Text Inbox","文本接收","텍스트 수신","Входящие сообщения"],
"ブラウザ":["Browser","浏览器","브라우저","Браузер"],
"設定":["Settings","设置","설정","Параметры"],
"SevTabOS について":["About SevTabOS","关于 SevTabOS","SevTabOS 정보","О SevTabOS"],
"Python Webアプリ":["Python Web App","Python Web应用","Python 웹 앱","Python Web-приложение"],
"ターミナル":["Terminal","终端","터미널","Терминал"],
"Linux Console — Alpine":["Linux Console — Alpine","Linux 控制台 — Alpine","Linux 콘솔 — Alpine","Linux Console — Alpine"],
"地震監視 — P2P地震情報":["Earthquake Monitor — P2P","地震监测 — P2P地震信息","지진 감시 — P2P 지진 정보","Мониторинг землетрясений — P2P"],
"Minecraft サーバー管理":["Minecraft Server","Minecraft 服务器管理","Minecraft 서버 관리","Управление сервером Minecraft"],
"タブレット通知":["Tablet Notifications","平板通知","태블릿 알림","Уведомления планшета"],

/* ===== start menu ===== */
"ファイル":["Files","文件","파일","Файлы"],
"共有メモ":["Shared Memo","共享记事","공유 메모","Общие заметки"],
"コンソール":["Console","控制台","콘솔","Консоль"],
"画面":["Screen","屏幕","화면","Экран"],
"タスク":["Tasks","任务","작업","Задачи"],
"MCサーバー":["MC Server","MC服务器","MC 서버","MC-сервер"],
"通知":["Notifications","通知","알림","Уведомления"],
"受信ボックス":["Inbox","收件箱","받은 편지함","Входящие"],
"QRコード":["QR Code","二维码","QR 코드","QR-код"],
"QR送信":["QR Send","QR发送","QR 보내기","Отправить QR"],
"地震監視":["Quake Monitor","地震监测","지진 감시","Мониторинг землетрясений"],
"SevTabOSについて":["About SevTabOS","关于 SevTabOS","SevTabOS 정보","О SevTabOS"],
"最近使った項目":["Recently used","最近使用","최근 사용","Недавние"],
"すべてのアプリ":["All apps","所有应用","모든 앱","Все приложения"],
"アプリがありません":["No apps","没有应用","앱이 없습니다","Нет приложений"],
"ゲスト":["Guest","访客","게스트","Гость"],
"ログアウト":["Log out","注销","로그아웃","Выйти"],
"ログアウトしますか？":["Log out?","要注销吗？","로그아웃하시겠습니까?","Выйти из системы?"],
"🔍 アプリや機能を検索...":["🔍 Search apps & features...","🔍 搜索应用和功能...","🔍 앱 및 기능 검색...","🔍 Поиск приложений и функций..."],
"見つかりません":["Not found","未找到","찾을 수 없습니다","Не найдено"],
"スタート":["Start","开始","시작","Пуск"],

/* ===== taskbar / desktop ===== */
"タスクバー":["Taskbar","任务栏","작업 표시줄","Панель задач"],
"ホーム":["Home","主页","홈","Главная"],
"画面共有":["Screen Share","屏幕共享","화면 공유","Демонстрация экрана"],
"VNC":["VNC","VNC","VNC","VNC"],
"タスク":["Tasks","任务","작업","Задачи"],
"INBOX":["INBOX","INBOX","INBOX","INBOX"],
"Python":["Python","Python","Python","Python"],
"地震":["Quake","地震","지진","Землетрясения"],
"MC":["MC","MC","MC","MC"],
"QR":["QR","QR","QR","QR"],

/* ===== common buttons ===== */
"開く":["Open","打开","열기","Открыть"],
"閉じる":["Close","关闭","닫기","Закрыть"],
"保存":["Save","保存","저장","Сохранить"],
"削除":["Delete","删除","삭제","Удалить"],
"追加":["Add","添加","추가","Добавить"],
"キャンセル":["Cancel","取消","취소","Отмена"],
"OK":["OK","确定","확인","ОК"],
"設定":["Settings","设置","설정","Параметры"],
"名前":["Name","名称","이름","Имя"],
"サイズ":["Size","大小","크기","Размер"],
"更新日時":["Modified","修改日期","수정 날짜","Изменено"],
"名前の変更":["Rename","重命名","이름 바꾸기","Переименовать"],
"パスをコピー":["Copy path","复制路径","경로 복사","Копировать путь"],
"ダウンロード":["Download","下载","다운로드","Скачать"],
"共有フォルダに追加":["Add to shared folder","添加到共享文件夹","공유 폴더에 추가","В общую папку"],
"新規フォルダ":["New folder","新建文件夹","새 폴더","Создать папку"],
"ファイルをアップロード":["Upload file","上传文件","파일 업로드","Загрузить файл"],
"壁紙を変更":["Change wallpaper","更换壁纸","배경화면 변경","Изменить обои"],
"最大化":["Maximize","最大化","최대화","Развернуть"],
"元に戻す":["Restore","还原","복원","Восстановить"],
"ピン留め":["Pin","固定","고정","Закрепить"],
"ピン留め/ピン解除":["Pin/Unpin","固定/取消固定","고정/고정 해제","Закрепить/Открепить"],
"非表示":["Hide","隐藏","숨기기","Скрыть"],
"カスタマイズ画面を開く":["Open customize","打开自定义","사용자 지정 열기","Открыть настройку"],
"プロセスを終了":["End process","结束进程","프로세스 끝내기","Завершить процесс"],
"PIDをコピー":["Copy PID","复制PID","PID 복사","Копировать PID"],
"テキストをコピー":["Copy text","复制文本","텍스트 복사","Копировать 텍스트"],
"すべてクリア":["Clear all","全部清除","모두 지우기","Очистить всё"],
"起動":["Launch","启动","실행","Запустить"],
"パッケージ名をコピー":["Copy package name","复制包名","패키지 이름 복사","Копировать имя пакета"],
"表示":["View","查看","보기","Вид"],
"編集":["Edit","编辑","편집","Изменить"],
"停止":["Stop","停止","중지","Остановить"],
"実行":["Run","运行","실행","Выполнить"],
"戻る":["Back","返回","뒤로","Назад"],
"変更":["Change","更改","변경","Изменить"],
"解除":["Clear","解除","해제","Сбросить"],
"送信":["Send","发送","보내기","Отправить"],
"全消去":["Clear all","全部删除","모두 삭제","Очистить всё"],
"再読込":["Reload","重新加载","새로고침","Обновить"],
"最近":["Recent","最近","최근","Недавние"],
"新しい順":["Newest","最新","최신순","Сначала новые"],
"古い順":["Oldest","最早","오래된순","Сначала старые"],
"件":["items","个","개","шт."],
"ログ":["Log","日志","로그","Журнал"],
"状態":["Status","状态","상태","Состояние"],
"背景":["Background","背景","배경","Фон"],
"前面":["Foreground","前台","포그라운드","На переднем плане"],
"可視":["Visible","可见","표시","Видимые"],
"稼働中":["Running","运行中","실행 중","Работает"],
"実行中":["Running","运行中","실행 중","Выполняется"],
"プロセス":["Processes","进程","프로세스","Процессы"],
"パフォーマンス":["Performance","性能","성능","Быстродействие"],
"メモリ":["Memory","内存","메모리","Память"],
"デバイス名":["Device name","设备名称","기기 이름","Имя устройства"],
"モデル":["Model","型号","모델","Модель"],
"インストール済み":["Installed","已安装","설치됨","Установлено"],
"ネットワーク":["Network","网络","네트워크","Сеть"],
"温度":["Temperature","温度","온도","Температура"],
"使用率":["Usage","使用率","사용률","Загрузка"],
"使用中":["Used","已用","사용 중","Используется"],
"使用可能":["Available","可用","사용 가능","Доступно"],
"プロセッサ":["Processor","处理器","프로세서","Процессор"],
"コア数":["Cores","核心数","코어 수","Ядро"],
"受信速度":["Receive","接收速度","수신 속도","Приём"],
"送信速度":["Send","发送速度","송신 속도","Передача"],
"合計":["Total","总计","합계","Всего"],
"現在の温度":["Current temp","当前温度","현재 온도","Текущая температура"],
"最高":["Max","最高","최고","Макс"],
"最低":["Min","最低","최저","Мин"],
"最終検知":["Last detected","最后检测","마지막 검지","Последнее обнаружение"],
"地震情報":["Earthquake info","地震信息","지진 정보","Сведения о землетрясении"],
"地震・津波情報（全履歴）":["Earthquake & tsunami (all)","地震海啸信息（全部）","지진·쓰나미 정보(전체)","Землетрясения и цунами (все)"],
"緊急地震速報（EEW）警報音":["EEW alert sound","地震速报（EEW）警报音","긴급 지진 속보(EEW) 경보음","Сигнал экстренного оповещения (EEW)"],
"警報音テスト":["Test alarm","测试警报音","경보음 테스트","Тест сигнала"],
"震度":["Intensity","震度","진도","Интенсивность"],
"強震モニタ (kmoni) を開く":["Open kmoni","打开强震监视器","강진 모니터 열기","Открыть kmoni"],
"地震速報":["Earthquake bulletin","地震速报","지진 속보","Сводки землетрясений"],
"地震通知":["Earthquake alerts","地震通知","지진 알림","Оповещения о землетрясениях"],
"テスト通知を送る":["Send test","发送测试","테스트 알림 보내기","Отправить тест"],
"スケジュール電源":["Scheduled power","定时电源","예약 전원","По расписанию"],
"毎日":["Daily","每天","매일","Ежедневно"],
"壁紙":["Wallpaper","壁纸","배경화면","Обои"],
"タスクバー":["Taskbar","任务栏","작업 표시줄","Панель задач"],
"ユーザー":["Users","用户","사용자","Пользователи"],
"ユーザー管理":["User management","用户管理","사용자 관리","Управление пользователями"],
"アカウント":["Account","账户","계정","Учётная запись"],
"パスワード":["Password","密码","비밀번호","Пароль"],
"ユーザー名":["Username","用户名","사용자 이름","Имя пользователя"],
"新しいパスワード":["New password","新密码","새 비밀번호","Новый пароль"],
"パスワードを変更しました":["Password changed","密码已更改","비밀번호가 변경되었습니다","Пароль изменён"],
"パスワード変更（自分）":["Change password (self)","更改密码（自己）","비밀번호 변경(본인)","Сменить пароль (свой)"],
"ログインしていません":["Not logged in","未登录","로그인되지 않음","Не выполнен вход"],
"ユーザーがいません":["No users","没有用户","사용자가 없습니다","Нет пользователей"],
"管理者":["Admin","管理员","관리자","Администратор"],
"ユーザー・設定・壁紙・ショートカットなどを全て初期状態に戻します。":["Resets all users, settings, wallpaper, shortcuts, etc. to defaults.","将所有用户、设置、壁纸、快捷方式等恢复为初始状态。","모든 사용자·설정·배경화면·바로가기를 초기 상태로 되돌립니다.","Сбрасывает всех пользователей, настройки, обои, ярлыки и т.д. до начального состояния."],
"初期化":["Factory reset","初始化","초기화","Сброс"],
"本当に初期化しますか？\n\nユーザー・設定・壁紙・ショートカット等が全て消え、初期設定画面に戻ります。\n/sdcard以下の個人ファイルは削除されません。":["Really factory reset?\n\nAll users, settings, wallpaper, shortcuts etc. will be erased and you will return to setup.\nPersonal files under /sdcard are NOT deleted.","确定要初始化吗？\n\n所有用户、设置、壁纸、快捷方式等将被清除，并返回初始设置画面。\n/sdcard下的个人文件不会被删除。","정말 초기화하시겠습니까?\n\n모든 사용자·설정·배경화면·바로가기가 삭제되고 초기 설정 화면으로 돌아갑니다.\n/sdcard 아래 개인 파일은 삭제되지 않습니다.","Выполнить сброс?\n\nВсе пользователи, настройки, обои и ярлыки будут удалены, вы вернётесь к начальной настройке.\nЛичные файлы в /sdcard НЕ удаляются."],
"最終確認: この操作は取り消せません。続行しますか？":["Final confirmation: this cannot be undone. Continue?","最终确认：此操作无法撤销。继续吗？","최종 확인: 이 작업은 되돌릴 수 없습니다. 계속하시겠습니까?","Окончательное подтверждение: действие необратимо. Продолжить?"],
"初期化に失敗しました（管理者権限が必要です）":["Reset failed (admin required)","初始化失败（需要管理员权限）","초기화 실패(관리자 권한 필요)","Сброс не удался (нужны права администратора)"],
"初期化に失敗しました: ":["Reset failed: ","初始化失败：","초기화 실패:","Сброс не удался: "],
"管理者はユーザーの追加・削除・パスワード変更ができます。初回セットアップは公式サイトのセットアップページから行います":["Admins can add/remove users and change passwords. Initial setup is done via the official site setup page.","管理员可以添加/删除用户和更改密码。首次设置请通过官方网站的设置页面进行。","관리자는 사용자 추가·삭제·비밀번호 변경이 가능합니다. 최초 설정은 공식 사이트의 설정 페이지에서 진행합니다.","Администраторы могут добавлять/удалять пользователей и менять пароли. Первоначальная настройка выполняется на странице настройки официального сайта."],
"ユーザー管理は管理者のみ":["User management is admin-only","用户管理仅限管理员","사용자 관리는 관리자만 가능","Управление пользователями доступно только администраторам"],
"共有を解除":["Unshare","取消共享","공유 해제","Отменить общий доступ"],
"共有を解除しますか？\n":["Unshare?\n","取消共享？\n","공유를 해제하시겠습니까?\n","Отменить общий доступ?\n"],
"共有するフォルダのパスを入力\n（例: /sdcard/Download, /sdcard/mcserver）":["Enter folder path to share\n(e.g. /sdcard/Download, /sdcard/mcserver)","输入要共享的文件夹路径\n（例如：/sdcard/Download、/sdcard/mcserver）","공유할 폴더 경로 입력\n(예: /sdcard/Download, /sdcard/mcserver)","Введите путь к папке для общего доступа\n(напр. /sdcard/Download, /sdcard/mcserver)"],
"タブレットに「通知へのアクセス」設定画面が開きます。「SevTabOS」をONにしてください":["The tablet's notification access settings will open. Turn ON \"SevTabOS\".","平板将打开「通知访问」设置画面。请开启「SevTabOS」。","태블릿의 '알림 액세스' 설정 화면이 열립니다. 'SevTabOS'를 켜주세요.","Откроются настройки доступа к уведомлениям. Включите \"SevTabOS\"."],
"通知アクセス: 未許可（下のボタンから設定してください）":["Notification access: not granted (use the button below)","通知访问：未授权（请使用下方按钮设置）","알림 액세스: 허용되지 않음(아래 버튼으로 설정)","Доступ к уведомлениям: не предоставлен (нажмите кнопку ниже)"],
"通知アクセス: 許可済み":["Notification access: granted","通知访问：已授权","알림 액세스: 허용됨","Доступ к уведомлениям: предоставлен"],
"通知へのアクセスを許可する":["Allow notification access","允许通知访问","알림 액세스 허용","Разрешить доступ к уведомлениям"],
"USB自動バックアップ":["USB auto backup","USB自动备份","USB 자동 백업","Автобэкап на USB"],
"バックアップ元（1行1パス、例:&#10;/sdcard/DCIM&#10;/sdcard/Documents&#10;※USBメモリが挿さっている時だけ実行":["Backup sources (one path per line, e.g.&#10;/sdcard/DCIM&#10;/sdcard/Documents&#10;*Runs only when USB drive is inserted","备份源（每行一个路径，如&#10;/sdcard/DCIM&#10;/sdcard/Documents&#10;*仅在插入U盘时运行","백업 소스(한 줄에 경로 하나, 예:&#10;/sdcard/DCIM&#10;/sdcard/Documents&#10;*USB 메모리 삽입 시에만 실행","Источники резервного копирования (по одному пути в строке, напр.&#10;/sdcard/DCIM&#10;/sdcard/Documents&#10;*Выполняется только при подключении USB)"],
"間隔":["Interval","间隔","간격","Интервал"],
"分ごと（15〜10080）":["min (15-10080)","分钟（15〜10080）","분마다(15~10080)","мин (15–10080)"],
"省電力時間帯":["Power saving hours","省电时段","절전 시간대","Часы энергосбережения"],
"電源":["Power","电源","전원","Питание"],
"バッテリー: 読込中...":["Battery: loading...","电池：加载中...","배터리: 불러오는 중...","Батарея: загрузка..."],
"通知する残量閾値(%)":["Notify below level (%)","通知电量阈值(%)","알림 배터리 임계값(%)","Порог уведомления (%)"],
"地震・通知":["Quake & Alerts","地震·通知","지진·알림","Землетрясения и оповещения"],
"パーソナライズ":["Personalization","个性化","개인 설정","Персонализация"],
"その他":["Other","其他","기타","Прочее"],
"一般":["General","常规","일반","Общие"],
"システム":["System","系统","시스템","Система"],
"ブラウザ起動URL":["Browser start URL","浏览器启动URL","브라우저 시작 URL","URL запуска браузера"],
"起動時に開くページ (URL)":["Page to open at startup (URL)","启动时打开的页面 (URL)","시작 시 열 페이지 (URL)","Страница при запуске (URL)"],
"空欄の場合は about:blank。保存はこのブラウザにのみ適用されます。":["If empty, about:blank. Applies to this browser only.","留空则为 about:blank。仅对此浏览器生效。","비워두면 about:blank. 이 브라우저에만 적용됩니다.","Если пусто — about:blank. Действует только для этого браузера."],
"テーマ":["Theme","主题","테마","Тема"],
"自動（OSに合わせる）":["Auto (follow OS)","自动（跟随系统）","자동(OS에 맞춤)","Авто (как в ОС)"],
"ライト":["Light","浅色","라이트","Светлая"],
"ダーク":["Dark","深色","다크","Тёмная"],
"ダークは画面全体を色反転して表示します":["Dark mode inverts colors on the whole screen","深色模式会反转整个屏幕的颜色","다크는 화면 전체의 색상을 반전합니다","Тёмная тема инвертирует цвета всего экрана"],
"表示モード":["Display mode","显示模式","화면 모드","Режим отображения"],
"自動（画面サイズで判定）":["Auto (by screen size)","自动（按屏幕尺寸判断）","자동(화면 크기로 판단)","Авто (по размеру экрана)"],
"PC表示":["PC view","PC显示","PC 보기","Вид ПК"],
"スマホ（iOS風）表示":["Mobile (iOS-style) view","手机（iOS风格）显示","모바일(iOS 스타일) 보기","Мобильный (iOS) вид"],
"スマホ表示はアイコンのみのタスクバーとiOS風UIになります":["Mobile view shows icon-only taskbar and iOS-style UI","手机显示为仅图标任务栏和iOS风格UI","모바일 보기는 아이콘 전용 작업 표시줄과 iOS 스타일 UI입니다","Мобильный вид: панель только с значками и интерфейс в стиле iOS"],
"デスクトップ ショートカット":["Desktop shortcuts","桌面快捷方式","바탕 화면 바로 가기","Ярлыки рабочего стола"],
"ショートカットはありません":["No shortcuts","没有快捷方式","바로 가기가 없습니다","Нет ярлыков"],
"言語":["Language","语言","언어","Язык"],
"タイムゾーン":["Time zone","时区","시간대","Часовой пояс"],
"このブラウザにのみ適用されます":["Applies to this browser only","仅对此浏览器生效","이 브라우저에만 적용됩니다","Действует только для этого браузера"],
"デバイスのタイムゾーン（自動）":["Device time zone (auto)","设备时区（自动）","기기 시간대(자동)","Часовой пояс устройства (авто)"],

/* ===== file explorer ===== */
"すべてクリア":["Clear all","全部清除","모두 지우기","Очистить всё"],
"名前で絞り込み":["Filter by name","按名称筛选","이름으로 필터","Фильтр по имени"],
"フォルダ名:":["Folder name:","文件夹名称：","폴더 이름:","Имя папли"],
"新しい名前:":["New name:","新名称：","새 이름:","Новое имя:"],
"共有フォルダ":["Shared folders","共享文件夹","공유 폴더","Общие папки"],
"表示用の絶対パス":["Absolute path","绝对路径","절대 경로","Абсолютный путь"],

/* ===== task manager ===== */
"タブレットのCPU・メモリ・温度・ネットワーク使用状況を表示します":["Shows CPU, memory, temperature and network usage","显示CPU、内存、温度和网络使用情况","CPU·메모리·온도·네트워크 사용량을 표시합니다","Показывает загрузку CPU, память, температуру и сеть"],

/* ===== misc ===== */
"なし（認証OFFまたは未ログイン）":["None (auth off or not logged in)","无（认证关闭或未登录）","없음(인증 OFF 또는 미로그인)","Нет (аутентификация выкл. или не выполнен вход)"],
"アプリ名で絞り込み":["Filter by app name","按应用名筛选","앱 이름으로 필터","Фильтр по имени приложения"],
"ブックマーク名":["Bookmark name","书签名称","북마크 이름","Имя закладки"],
"現在のページをブックマーク":["Bookmark current page","收藏当前页面","현재 페이지 북마크","В закладки"],
"ブラウザで開く":["Open in browser","在浏览器中打开","브라우저에서 열기","Открыть в браузере"],
"端末で開く":["Open on device","在设备上打开","기기에서 열기","Открыть на устройстве"],
"スマホからテキスト送信":["Send text from phone","从手机发送文本","휴대폰에서 텍스트 보내기","Отправить текст с телефона"],
"スマホからアクセス":["Access from phone","从手机访问","휴대폰에서 접속","Доступ с телефона"],
"読み取り → テキスト入力 → 送信（受信はINBOX）":["Read → type → send (received in INBOX)","读取 → 输入文本 → 发送（接收在INBOX）","읽기 → 텍스트 입력 → 전송(수신은 INBOX)","Чтение → ввод → отправка (входящие — INBOX)"],
"コマンド入力 (例: ls -la, df -h, ip addr)":["Command (e.g. ls -la, df -h, ip addr)","命令（例：ls -la, df -h, ip addr）","명령어 입력(예: ls -la, df -h, ip addr)","Команда (напр. ls -la, df -h, ip addr)"],
"コマンド入力...":["Enter command...","输入命令...","명령어 입력...","Введите команду..."],
"コマンド":["Command","命令","명령","Команда"],
"保存して実行":["Save & run","保存并运行","저장 후 실행","Сохранить и запустить"],
"常駐シェル: cd等の状態が維持 / タイムアウト15秒":["Persistent shell: cd etc. state kept / 15s timeout","常驻Shell：保持cd等状态 / 超时15秒","상주 셸: cd 등의 상태 유지 / 타임아웃 15초","Постоянный shell: состояние cd и т.п. сохраняется / таймаут 15 с"],
"実行中のPythonはありません":["No Python running","没有正在运行的Python","실행 중인 Python이 없습니다","Нет запущенных Python"],
"サーバーコマンド（例: say hello, list, save-all）":["Server command (e.g. say hello, list, save-all)","服务器命令（例：say hello, list, save-all）","서버 명령(예: say hello, list, save-all)","Команда сервера (напр. say hello, list, save-all)"],
"アプリが待ち受けているポート番号":["Port the app listens on","应用监听的端口号","앱이 수신 대기 중인 포트 번호","Порт, который слушает приложение"],
"テキスト入力":["Text input","文本输入","텍스트 입력","Ввод текста"],
"まだ何も届いていません":["Nothing received yet","还没有收到任何内容","아직 수신된 내용이 없습니다","Пока ничего не получено"],
"通知はまだありません":["No notifications yet","还没有通知","알림이 아직 없습니다","Пока нет уведомлений"],
"重要度":["Importance","重要性","중요도","Важность"],
"外す":["Remove","移除","제거","Убрать"],
"ボタンの表示/非表示・並び替え・カスタムボタン追加（このブラウザに保存）":["Show/hide, reorder & add custom buttons (saved in this browser)","显示/隐藏、排序、添加自定义按钮（保存在此浏览器）","버튼 표시/숨기기·정렬·사용자 지정 버튼 추가(이 브라우저에 저장)","Показ/скрытие, порядок и свои кнопки (сохраняется в этом браузере)"],
"カスタムボタンはありません":["No custom buttons","没有自定义按钮","사용자 지정 버튼이 없습니다","Нет пользовательских кнопок"],
"カスタムボタン（URLを開く）":["Custom button (opens URL)","自定义按钮（打开URL）","사용자 지정 버튼(URL 열기)","Своя кнопка (открывает URL)"],
"使い方: 長押しで並び替え":["Tip: long-press to reorder","用法：长按排序","사용법: 길게 눌러 정렬","Совет: удерживайте для изменения порядка"],
"アイコンを約0.5秒長押ししてドラッグすると並び替えられます":["Long-press an icon ~0.5s then drag to reorder","长按图标约0.5秒后拖动即可排序","아이콘을 약 0.5초 길게 눌러 드래그하면 정렬됩니다","Удерживайте значок ~0.5 с и перетащите для изменения порядка"],
"選択: ":["Selected: ","已选：","선택:","Выбрано: "],
"状態確認":["Check status","状态检查","상태 확인","Проверить состояние"],
"発表時にアラーム音量で約20秒鳴動。地域は地震予報区名の一部で指定（「千葉」なら千葉県全域が対象）。空欄なら全国のEEWで鳴る":["Plays ~20s alarm at alarm volume on announcement. Regions match part of forecast area names (e.g. \"Chiba\" covers all Chiba). Empty = nationwide EEW.","发布时以警报音量响约20秒。地区按地震预报区名的一部分指定（如「千叶」覆盖千叶县全域）。留空则全国EEW都响。","발표 시 알람 음량으로 약 20초 울립니다. 지역은 지진 예보구 명칭 일부로 지정(예: '지바'는 지바현 전체). 비우면 전국 EEW에서 울림.","При объявлении звучит сигнал ~20 с на громкости будильника. Регионы задаются частью названия прогностического района (напр. «Chiba» — вся префектура). Пусто = все EEW по стране."],
"地震・津波情報（全履歴）":["Earthquake & tsunami info (full history)","地震海啸信息（全部历史）","지진·쓰나미 정보(전체 기록)","Землетрясения и цунами (вся история)"],
"タブレット通知":["Tablet notifications","平板通知","태블릿 알림","Уведомления планшета"],
"タスクバー「QR送信」のQRをスマホで読み取って送信できます":["Scan the taskbar \"QR Send\" code with your phone to send text","用手机扫描任务栏「QR发送」的二维码即可发送文本","작업 표시줄 'QR 보내기' QR을 휴대폰으로 스캔해 전송할 수 있습니다","Отсканируйте QR «Отправить QR» на панели задач телефоном, чтобы отправить текст"],
"※ X-Frame-Options/CSPで埋め込みを拒否するサイトは表示できません":["* Sites blocking embedding via X-Frame-Options/CSP cannot be shown","※ 拒绝嵌入的站点（X-Frame-Options/CSP）无法显示","* X-Frame-Options/CSP로 임베딩을 거부하는 사이트는 표시할 수 없습니다","* Сайты, запрещающие встраивание (X-Frame-Options/CSP), не отображаются"],
"※ 保存するとタブレット側にも反映（数秒で自動同期）":["* Saved settings also sync to the tablet (auto, within seconds)","※ 保存后也会同步到平板（数秒内自动同步）","* 저장하면 태블릿에도 반영됩니다(몇 초 내 자동 동기화)","* Сохранённые настройки также синхронизируются с планшетом (автоматически, за секунды)"],
"サーバーに接続できません":["Cannot connect to server","无法连接服务器","서버에 연결할 수 없습니다","Не удаётся подключиться к серверу"],

/* ===== settings deep-dive / status / icons ===== */
"/root/mcctl.sh 経由でAlpineシェルを操作。コンソール入力はFIFO経由でサーバーに届きます":["Operate the Alpine shell via /root/mcctl.sh. Console input reaches the server via FIFO","通过 /root/mcctl.sh 操作 Alpine shell。控制台输入经由 FIFO 送达服务器","/root/mcctl.sh를 통해 Alpine 셸을 조작합니다. 콘솔 입력은 FIFO를 통해 서버에 전달됩니다","Управление оболочкой Alpine через /root/mcctl.sh. Ввод консоли попадает на сервер через FIFO"],
"/sdcard以下の個人ファイルは削除されません。":["Personal files under /sdcard are not deleted.","/sdcard下的个人文件不会被删除。","/sdcard 아래 개인 파일은 삭제되지 않습니다.","Личные файлы в /sdcard не удаляются."],
"0=通知なし。常時接続時の充電切り忘れ防止用":["0 = no notification. Prevents forgetting to unplug when always connected","0=不通知。用于防止常时连接时忘记拔掉充电器","0=알림 없음. 상시 연결 시 충전기를 꽂아두는 것을 방지","0 = без уведомления. Защита от забытой зарядки при постоянном подключении"],
"5秒ごと自動更新 / 「終了」はバックグラウンド強制終了＋su kill":["Auto-refresh every 5s / \"End\" force-kills in background + su kill","每5秒自动刷新 / 「结束」为后台强制结束＋su kill","5초마다 자동 새로고침 / '종료'는 백그라운드 강제 종료+su kill","Автообновление каждые 5 с / «Завершить» — принудительное завершение в фоне + su kill"],
"AP アプリ":["AP Apps","AP 应用","AP 앱","AP Приложения"],
"CON コンソール":["CON Console","CON 控制台","CON 콘솔","CON Консоль"],
"EEW警報音: 確認中...":["EEW alarm: checking...","EEW警报音：检查中...","EEW 경보음: 확인 중...","EEW-сигнал: проверка..."],
"Flask導入":["Install Flask","安装Flask","Flask 설치","Установить Flask"],
"INBOX 受信":["INBOX Receive","INBOX 接收","INBOX 수신","INBOX Приём"],
"MC サーバー":["MC Server","MC 服务器","MC 서버","MC Сервер"],
"NT 通知":["NT Notify","NT 通知","NT 알림","NT Уведомления"],
"ONでCPUガバナーをpowersaveに変更（発熱・消費電力を抑制。重い処理は遅くなります）":["When ON, sets CPU governor to powersave (reduces heat & power. Heavy tasks get slower)","开启后将CPU调速器设为powersave（降低发热和功耗，繁重任务会变慢）","ON이면 CPU 가버너를 powersave로 변경(발열·전력 절감. 무거운 작업은 느려짐)","При включении задаёт governor powersave (меньше нагрев и энергопотребление; тяжёлые задачи медленнее)"],
"P2P地震情報WebSocketでリアルタイム監視（切断時は気象庁データの30秒ポーリングに切替）。震度1以上・EEW・津波警報を通知":["Monitors P2P earthquake data via WebSocket in real time (falls back to 30s JMA polling on disconnect). Notifies intensity 1+, EEW and tsunami warnings","通过WebSocket实时监测P2P地震信息（断线时切换为气象厅数据30秒轮询）。震度1以上・EEW・海啸警报会通知","P2P 지진 정보를 WebSocket으로 실시간 감시(끊기면 기상청 데이터 30초 폴링으로 전환). 진도1 이상·EEW·쓰나미 경보 알림","Мониторинг P2P-данных о землетрясениях через WebSocket в реальном времени (при обрыве — опрос JMA каждые 30 с). Уведомления: интенсивность 1+, EEW и цунами"],
"Python3+pip導入":["Install Python3+pip","安装Python3+pip","Python3+pip 설치","Установить Python3+pip"],
"Pythonスクリプト(/sdcard/python/)やAlpineコマンドをデスクトップアイコン化。コマンドはバックグラウンド推奨（末尾に & を付ける）。":["Turn Python scripts (/sdcard/python/) and Alpine commands into desktop icons. Background recommended for commands (append &).","将Python脚本（/sdcard/python/）和Alpine命令做成桌面图标。命令建议后台运行（末尾加 &）。","Python 스크립트(/sdcard/python/)와 Alpine 명령을 바탕 화면 아이콘으로 만듭니다. 명령은 백그라운드 권장(끝에 & 추가).","Превращает Python-скрипты (/sdcard/python/) и команды Alpine в значки рабочего стола. Команды рекомендуется запускать в фоне (добавьте & в конец)."],
"SCR 画面":["SCR Screen","SCR 屏幕","SCR 화면","SCR Экран"],
"Streamlit導入":["Install Streamlit","安装Streamlit","Streamlit 설치","Установить Streamlit"],
"TM タスク":["TM Tasks","TM 任务","TM 작업","TM Задачи"],
"Tkinter/X11導入":["Install Tkinter/X11","安装Tkinter/X11","Tkinter/X11 설치","Установить Tkinter/X11"],
"USB: 確認中... / 最終実行: -":["USB: checking... / Last run: -","USB：检查中... / 最后执行：-","USB: 확인 중... / 마지막 실행: -","USB: проверка... / Последний запуск: -"],
"USBメモリ（/storage/XXXX-XXXX）が挿さっている時だけ動作。コピーは差分（新規・更新ファイルのみ）。フォルダ構造を維持してコピーします":["Runs only when a USB drive (/storage/XXXX-XXXX) is inserted. Copies only new/changed files, preserving folder structure","仅在插入USB存储器（/storage/XXXX-XXXX）时运行。仅复制新增/更新的文件，保持文件夹结构","USB 메모리(/storage/XXXX-XXXX)가 연결된 경우에만 동작. 새·업데이트 파일만 복사하며 폴더 구조 유지","Работает только при подключённой USB-флешке (/storage/XXXX-XXXX). Копируются только новые/изменённые файлы с сохранением структуры"],
"WEB ブラウザ":["WEB Browser","WEB 浏览器","WEB 브라우저","WEB Браузер"],
"Web UIのデスクトップ背景とタブレットの壁紙の両方に適用されます（最大10MB）":["Applied to both the Web UI desktop background and tablet wallpaper (max 10MB)","同时应用于Web UI桌面背景和平板壁纸（最大10MB）","Web UI 바탕 화면 배경과 태블릿 배경화면 모두에 적용됩니다(최대 10MB)","Применяется и к фону Web UI, и к обоям планшета (макс. 10 МБ)"],
"WebSocket: 確認中...":["WebSocket: checking...","WebSocket：检查中...","WebSocket: 확인 중...","WebSocket: проверка..."],
"X11画面":["X11 display","X11画面","X11 화면","Экран X11"],
"_ 端末":["_ Terminal","_ 终端","_ 터미널","_ Терминал"],
"↻ 再起動":["↻ Reboot","↻ 重启","↻ 재부팅","↻ Перезагрузка"],
"⇅ ネットワーク":["⇅ Network","⇅ 网络","⇅ 네트워크","⇅ Сеть"],
"■ 停止":["■ Stop","■ 停止","■ 중지","■ Стоп"],
"▣ ファイル":["▣ Files","▣ 文件","▣ 파일","▣ Файлы"],
"▤ メモリ":["▤ Memory","▤ 内存","▤ 메모리","▤ Память"],
"▶ 起動":["▶ Launch","▶ 启动","▶ 실행","▶ Запуск"],
"▶実行":["▶ Run","▶ 运行","▶ 실행","▶ Выполнить"],
"⚡ システム":["⚡ System","⚡ 系统","⚡ 시스템","⚡ Система"],
"✎ メモ":["✎ Memo","✎ 记事","✎ 메모","✎ Заметка"],
"⬆ アップロード":["⬆ Upload","⬆ 上传","⬆ 업로드","⬆ Загрузка"],
"に自動再起動":["reboot","自动重启","자동 재부팅","автоперезагрузка"],
"まだ検知なし":["None detected yet","尚未检测","아직 검지 없음","Пока не обнаружено"],
"アイコンのみ表示（ラベル非表示・コンパクト）":["Icons only (no labels, compact)","仅显示图标（无标签・紧凑）","아이콘만 표시(라벨 숨김·콤팩트)","Только значки (без подписей, компактно)"],
"クリア":["Clear","清除","지우기","Очистить"],
"クリックでタップ / su権限が必要です / WebSocket接続時は約2.5fpsで低遅延配信（未接続時は1.5秒ポーリング）":["Click to tap / su required / ~2.5fps low-latency over WebSocket (1.5s polling when disconnected)","点击发送触摸 / 需要su权限 / WebSocket连接时约2.5fps低延迟（未连接时1.5秒轮询）","클릭으로 탭 / su 권한 필요 / WebSocket 연결 시 약 2.5fps 저지연(미연결 시 1.5초 폴링)","Нажатие = касание / нужны права su / ~2,5 к/с при WebSocket (иначе опрос 1,5 с)"],
"コピー":["Copy","复制","복사","Копировать"],
"スケジュール保存":["Save schedule","保存计划","일정 저장","Сохранить расписание"],
"テスト通知":["Test notification","测试通知","테스트 알림","Тестовое уведомление"],
"バックアップ: 確認中...":["Backup: checking...","备份：检查中...","백업: 확인 중...","Бэкап: проверка..."],
"プロセスなし":["No processes","没有进程","프로세스 없음","Нет процессов"],
"ログイン: 確認中...":["Login: checking...","登录：检查中...","로그인: 확인 중...","Вход: проверка..."],
"今すぐ実行":["Run now","立即执行","지금 실행","Запустить сейчас"],
"共有":["Share","共享","공유","Общий доступ"],
"初期化する":["Reset","初始化","초기화","Сбросить"],
"取得失敗":["Fetch failed","获取失败","가져오기 실패","Ошибка получения"],
"受信":["Receive","接收","수신","Приём"],
"地震通知: 確認中...":["Quake alerts: checking...","地震通知：检查中...","지진 알림: 확인 중...","Оповещения о землетрясениях: проверка..."],
"壁紙を解除":["Remove wallpaper","移除壁纸","배경화면 제거","Убрать обои"],
"実行後は初期設定画面に戻ります。":["After running, you will return to the initial setup screen.","执行后将返回初始设置画面。","실행 후 초기 설정 화면으로 돌아갑니다.","После выполнения вы вернётесь к начальному экрану настройки."],
"時計・デスクトップの時刻表示に使用。このブラウザにのみ適用されます":["Used for clock & desktop time display. Applies to this browser only","用于时钟和桌面时间显示。仅对此浏览器生效","시계·바탕 화면 시간 표시에 사용. 이 브라우저에만 적용됩니다","Используется для часов и времени на рабочем столе. Действует только для этого браузера"],
"更新":["Refresh","刷新","새로고침","Обновить"],
"最終検知: -":["Last detected: -","最后检测：-","마지막 검지: -","Последнее обнаружение: -"],
"状態: 確認中...":["Status: checking...","状态：检查中...","상태: 확인 중...","Состояние: проверка..."],
"画像を選択して設定":["Select an image to set","选择图片进行设置","이미지를 선택해 설정","Выберите изображение"],
"省電力: 確認中...":["Power saving: checking...","省电：检查中...","절전: 확인 중...","Энергосбережение: проверка..."],
"確認中...":["Checking...","检查中...","확인 중...","Проверка..."],
"移動":["Move","移动","이동","Переместить"],
"終了":["End","结束","종료","Завершить"],
"自動再起動はsu rebootを使用（要root）。省電力時間帯は画面輝度を20に下げ、終了時に元の輝度へ戻します":["Auto-reboot uses su reboot (root required). Power-saving hours dim screen to 20 and restore brightness after.","自动重启使用su reboot（需要root）。省电时段将屏幕亮度降至20，结束时恢复原亮度","자동 재부팅은 su reboot 사용(root 필요). 절전 시간대는 화면 밝기를 20으로 낮추고 종료 시 원래 밝기로 복원","Автоперезагрузка использует su reboot (нужен root). В часы энергосбережения яркость снижается до 20 и восстанавливается после."],
"選択:":["Selected:","已选：","선택:","Выбрано:"],
"（画面輝度を下げます。日付またぎOK）":["(dims screen brightness. Overnight OK)","（降低屏幕亮度。可跨天）","(화면 밝기 감소. 자정 넘김 OK)","(снижает яркость экрана. Через полночь — ОК)"],
"＋ フォルダ":["＋ Folder","＋ 文件夹","＋ 폴더","＋ Папка"],
"＋ 共有追加":["＋ Add share","＋ 添加共享","＋ 공유 추가","＋ Добавить доступ"],
"🌊 地震・通知":["🌊 Quake & Alerts","🌊 地震·通知","🌊 지진·알림","🌊 Землетрясения и оповещения"],
"🌡 温度":["🌡 Temperature","🌡 温度","🌡 온도","🌡 Температура"],
"🎨 パーソナライズ":["🎨 Personalization","🎨 个性化","🎨 개인 설정","🎨 Персонализация"],
"👤 アカウント":["👤 Account","👤 账户","👤 계정","👤 Учётная запись"],
"📦 選択をZIP":["📦 ZIP selection","📦 选中项ZIP","📦 선택을 ZIP","📦 ZIP выбранного"],
"🖥 一般":["🖥 General","🖥 常规","🖥 일반","🖥 Общие"],
"🧩 その他":["🧩 Other","🧩 其他","🧩 기타","🧩 Прочее"],

/* ===== login / setup ===== */
"サインイン":["Sign in","登录","로그인","Вход"],
"次へ":["Next","下一步","다음","Далее"],
"パスワードを入力してください":["Enter your password","请输入密码","비밀번호를 입력하세요","Введите пароль"],
"← 別のユーザー":["← Different user","← 其他用户","← 다른 사용자","← Другой пользователь"],
"← 戻る":["← Back","← 返回","← 뒤로","← Назад"],
"アカウントの作成":["Create account","创建账户","계정 만들기","Создать учётную запись"],
"パスワード（4文字以上）":["Password (4+ characters)","密码（4位以上）","비밀번호(4자 이상)","Пароль (мин. 4)"],
"パスワード（確認）":["Confirm password","确认密码","비밀번호 확인","Подтвердите пароль"],
"作成して完了":["Create & finish","创建并完成","만들고 완료","Создать и завершить"],
"SevTabOS へようこそ":["Welcome to SevTabOS","欢迎使用 SevTabOS","SevTabOS에 오신 것을 환영합니다","Добро пожаловать в SevTabOS"],
"初期設定を行います。":["Let's do the initial setup.","进行初始设置。","초기 설정을 진행합니다.","Выполните начальную настройку."],
"・管理者アカウントの作成":["・Create an admin account","・创建管理员账户","・관리자 계정 만들기","・Создание учётной записи администратора"],
"・追加ユーザーは後から設定画面で作成できます":["・Additional users can be created later in Settings","・可稍后在设置中创建其他用户","・추가 사용자는 나중에 설정에서 만들 수 있습니다","・Дополнительных пользователей можно создать позже в настройках"],
"/sdcard以下のファイルはそのまま残ります":["Files under /sdcard are kept as-is","/sdcard下的文件将保留","/sdcard 아래 파일은 그대로 유지됩니다","Файлы в /sdcard сохраняются"],
"初期セットアップが必要です":["Initial setup required","需要初始设置","초기 설정이 필요합니다","Требуется начальная настройка"],
"このSevTabOSデバイスはまだセットアップされていません。":["This SevTabOS device has not been set up yet.","此SevTabOS设备尚未完成设置。","이 SevTabOS 기기는 아직 설정되지 않았습니다.","Это устройство SevTabOS ещё не настроено."],
"セットアップは公式サイトの手順に従って行います。":["Setup is performed following the official site instructions.","请按照官方网站的步骤进行设置。","설정은 공식 사이트의 절차에 따라 진행합니다.","Настройка выполняется по инструкции с официального сайта."],
"公式サイトのセットアップページを開く":["Open the official site setup page","打开官方网站设置页面","공식 사이트 설정 페이지 열기","Открыть страницу настройки на официальном сайте"],
"ユーザー名を入力してください":["Please enter a username","请输入用户名","사용자 이름을 입력하세요","Введите имя пользователя"],
"登録されていないユーザーです":["User not registered","用户未注册","등록되지 않은 사용자입니다","Пользователь не зарегистрирован"],
"パスワードが正しくありません":["Incorrect password","密码不正确","비밀번호가 올바르지 않습니다","Неверный пароль"],
"パスワードが一致しません":["Passwords do not match","两次输入的密码不一致","비밀번호가 일치하지 않습니다","Пароли не совпадают"],
"セットアップに失敗しました":["Setup failed","设置失败","설정에 실패했습니다","Настройка не удалась"],
"ユーザー名とパスワードを入力してください":["Please enter username and password","请输入用户名和密码","사용자 이름과 비밀번호를 입력하세요","Введите имя пользователя и пароль"],
"言語 / Language":["言語 / Language","语言 / Language","언어 / Language","Язык / Language"],
"言語を選択":["Select language","选择语言","언어 선택","Выберите язык"],
"表示言語を選んでください。あとから設定で変更できます。":["Choose the display language. You can change it later in Settings.","请选择显示语言。之后可在设置中更改。","표시 언어를 선택하세요. 나중에 설정에서 변경할 수 있습니다.","Выберите язык интерфейса. Его можно изменить позже в настройках."],
"パスワード設定":["Password setup","密码设置","비밀번호 설정","Настройка пароля"],
"のパスワードを設定してください。":[" — please set a password.","的密码。请设置。","의 비밀번호를 설정하세요."," — задайте пароль."],
"タイムゾーンと地域":["Time zone & region","时区与地区","시간대 및 지역","Часовой пояс и регион"],
"パスワードは4文字以上で入力してください":["Password must be at least 4 characters","密码需至少4个字符","비밀번호는 4자 이상이어야 합니다","Пароль должен быть не менее 4 символов"],
"居住地域":["Region","地区","거주 지역","Регион проживания"],
"日本":["Japan","日本","일본","Япония"],
"日本以外":["Outside Japan","日本以外","일본 이외","Вне Японии"],
"日本以外（EEW無効）":["Outside Japan (EEW disabled)","日本以外（EEW无效）","일본 이외(EEW 비활성)","Вне Японии (EEW отключено)"],
"EEW（緊急地震速報）は日本国内のみ有効です。日本以外を選ぶと自動的に無効になります":["EEW (earthquake early warning) is only available in Japan. Selecting outside Japan disables it automatically.","EEW（紧急地震速报）仅在日本国内有效。选择日本以外将自动禁用。","EEW(긴급 지진 속보)는 일본 국내에서만 유효합니다. 일본 이외를 선택하면 자동으로 비활성화됩니다.","EEW (экстренное оповещение о землетрясении) доступно только в Японии. При выборе другой страны оно отключается автоматически."],
"EEWは無効です（居住地域が日本以外に設定されています）":["EEW is disabled (region is set outside Japan)","EEW已禁用（居住地区设置为日本以外）","EEW가 비활성화되었습니다(거주 지역이 일본 이외로 설정됨)","EEW отключено (регион проживания — вне Японии)"],
"EEW警報音: 無効（海外）":["EEW alarm: disabled (overseas)","EEW警报音：无效（海外）","EEW 경보음: 비활성(해외)","EEW-сигнал: отключено (за рубежом)"],
"地震通知: ON（タップでOFF）":["Quake alerts: ON (tap for OFF)","地震通知：ON（点击关闭）","지진 알림: ON(탭하여 끄기)","Оповещения о землетрясениях: ВКЛ (нажмите для выкл.)"],
"地震通知: OFF（タップでON）":["Quake alerts: OFF (tap for ON)","地震通知：OFF（点击开启）","지진 알림: OFF(탭하여 켜기)","Оповещения о землетрясениях: ВЫКЛ (нажмите для вкл.)"],
"EEW警報音: ON（タップでOFF）":["EEW alarm: ON (tap for OFF)","EEW警报音：ON（点击关闭）","EEW 경보음: ON(탭하여 끄기)","EEW-сигнал: ВКЛ (нажмите для выкл.)"],
"EEW警報音: OFF（タップでON）":["EEW alarm: OFF (tap for ON)","EEW警报音：OFF（点击开启）","EEW 경보음: OFF(탭하여 켜기)","EEW-сигнал: ВЫКЛ (нажмите для вкл.)"],
"WebSocket: 接続中（リアルタイム監視）":["WebSocket: connected (real-time)","WebSocket：已连接（实时监测）","WebSocket: 연결됨(실시간 감시)","WebSocket: подключено (в реальном времени)"],
"WebSocket: 未接続（30秒ポーリング監視中）":["WebSocket: disconnected (30s polling)","WebSocket：未连接（30秒轮询监测中）","WebSocket: 미연결(30초 폴링 감시 중)","WebSocket: отключено (опрос каждые 30 с)"],
"WebSocket接続中":["WebSocket connected","WebSocket已连接","WebSocket 연결됨","WebSocket подключён"],
"WebSocket未接続（ポーリング監視中）":["WebSocket disconnected (polling)","WebSocket未连接（轮询监测中）","WebSocket 미연결(폴링 감시 중)","WebSocket отключён (опрос)"],
"最終検知: ":["Last detected: ","最后检测：","마지막 검지: ","Последнее обнаружение: "],
"気象庁":["JMA","气象厅","기상청","ЯМА"],
"（データ無通信）":["(no data)","（无数据）","(데이터 없음)","(нет данных)"],
"表示と通知":["Display & notifications","显示与通知","표시 및 알림","Отображение и уведомления"],
"あとから設定で変更できます。":["You can change these later in Settings.","之后可在设置中更改。","나중에 설정에서 변경할 수 있습니다.","Их можно изменить позже в настройках."],
"EEW警報音":["EEW alarm sound","EEW警报音","EEW 경보음","Сигнал EEW"],
"居住地域が日本以外のためEEWは無効です":["EEW is disabled because your region is outside Japan","因居住地区为日本以外，EEW已禁用","거주 지역이 일본 이외이므로 EEW가 비활성화됩니다","EEW отключено, так как регион проживания — вне Японии"],
"収集を有効にする":["Enable data collection","启用数据收集","데이터 수집 활성화","Включить сбор данных"],
"匿名の動作データを記録できます。ユーザー名・ファイル名・通知本文など個人が特定できる情報は収集しません。":["Records anonymous usage data. No personally identifiable information such as usernames, file names, or notification text is collected.","可记录匿名使用数据。不收集用户名、文件名、通知正文等可识别个人的信息。","익명 사용 데이터를 기록할 수 있습니다. 사용자 이름·파일 이름·알림 본문 등 개인을 특정할 수 있는 정보는 수집하지 않습니다.","Записывает анонимные данные об использовании. Личные данные (имена пользователей, имена файлов, текст уведомлений) не собираются."],
"データはタブレット内に保存され、あとから設定→データ収集でPCに取り出せます。":["Data is stored on the tablet and can be exported to a PC later via Settings → Data collection.","数据保存在平板内，之后可通过设置→数据收集导出到电脑。","데이터는 태블릿에 저장되며 나중에 설정→데이터 수집에서 PC로 추출할 수 있습니다.","Данные хранятся на планшете и позже их можно выгрузить на ПК через Настройки → Сбор данных."],
"言語・タイムゾーン・表示・通知の選択":["Language, time zone, display & notifications","语言、时区、显示与通知","언어·시간대·표시·알림 선택","Язык, часовой пояс, отображение и уведомления"],

/* ===== Googleログイン ===== */
"Googleでログイン":["Sign in with Google","使用Google账号登录","Google로 로그인","Войти через Google"],
"Googleアカウントで作成":["Create with Google account","使用Google账号创建","Google 계정으로 만들기","Создать через Google"],
"Googleアカウント連携":["Link Google account","关联Google账号","Google 계정 연동","Привязка аккаунта Google"],
"アカウント連携":["Account linking","账号关联","계정 연동","Привязка аккаунта"],
"このGoogleアカウントはまだ連携されていません。":["This Google account is not linked yet.","此Google账号尚未关联。","이 Google 계정은 아직 연동되지 않았습니다.","Этот аккаунт Google ещё не привязан."],
"連携してログイン":["Link & sign in","关联并登录","연동하고 로그인","Привязать и войти"],
"Google連携":["Link Google","Google关联","Google 연동","Привязать Google"],
"連携解除":["Unlink","解除关联","연동 해제","Отвязать"],
"Google連携を解除しますか？":["Unlink this Google account?\n","解除此Google账号的关联？\n","이 Google 계정 연동을 해제하시겠습니까?\n","Отвязать этот аккаунт Google?\n"],
"Google連携に失敗しました":["Google linking failed","Google关联失败","Google 연동 실패","Ошибка привязки Google"],
"Googleログインに失敗しました":["Google sign-in failed","Google登录失败","Google 로그인 실패","Ошибка входа через Google"],
"Googleログインを開始できません":["Could not start Google sign-in","无法开始Google登录","Google 로그인을 시작할 수 없습니다","Не удалось начать вход через Google"],
"別の端末で google.com/device を開き、下のコードを入力してください。":["Open google.com/device on another device and enter the code below.","请在其他设备上打开 google.com/device 并输入以下代码。","다른 기기에서 google.com/device를 열고 아래 코드를 입력하세요.","Откройте google.com/device на другом устройстве и введите код ниже."],
"認証を待っています…":["Waiting for authorization…","等待授权…","인증 대기 중…","Ожидание авторизации…"],
"または":["or","或","또는","или"],

/* ===== data collector ===== */
"📊 データ収集":["📊 Data Collection","📊 数据收集","📊 데이터 수집","📊 Сбор данных"],
"データ収集":["Data Collection","数据收集","데이터 수집","Сбор данных"],
"収集: 確認中...":["Collecting: checking...","收集：检查中...","수집: 확인 중...","Сбор: проверка..."],
"収集: ON（タップでOFF）":["Collecting: ON (tap for OFF)","收集：ON（点击关闭）","수집: ON(탭하여 끄기)","Сбор: ВКЛ (нажмите для выкл.)"],
"収集: OFF（タップでON）":["Collecting: OFF (tap for ON)","收集：OFF（点击开启）","수집: OFF(탭하여 켜기)","Сбор: ВЫКЛ (нажмите для вкл.)"],
"メトリクス（電池・CPU・メモリ・ネットワーク）・加速度センサー・地震/通知/アプリ起動イベントを匿名で記録します。ユーザー名・ファイル名・通知本文など個人が特定できる情報は収集しません":["Records metrics (battery, CPU, memory, network), accelerometer, and quake/notification/app-launch events anonymously. No personally identifiable info such as usernames, file names, or notification text is collected.","匿名记录指标（电池、CPU、内存、网络）、加速度传感器以及地震/通知/应用启动事件。不收集用户名、文件名、通知正文等可识别个人的信息。","배터리·CPU·메모리·네트워크 등 메트릭, 가속도 센서, 지진/알림/앱 실행 이벤트를 익명으로 기록합니다. 사용자명·파일명·알림 본문 등 개인을 식별할 수 있는 정보는 수집하지 않습니다.","Анонимно записывает метрики (батарея, CPU, память, сеть), акселерометр и события (землетрясения/уведомления/запуск приложений). Личные данные — имена пользователей, имена файлов, текст уведомлений — не собираются."],
"記録間隔":["Interval","记录间隔","기록 간격","Интервал"],
"秒":["sec","秒","초","с"],
"送信先URL（空欄=このタブレット内のみに保存）":["Destination URL (blank = keep on this tablet only)","发送目标URL（留空=仅保存在此平板）","전송 대상 URL(비우면 이 태블릿에만 저장)","URL назначения (пусто = хранить только на планшете)"],
"今すぐ送信":["Send now","立即发送","지금 전송","Отправить сейчас"],
"今すぐ記録":["Record now","立即记录","지금 기록","Записать сейчас"],
"全削除":["Delete all","全部删除","전체 삭제","Удалить всё"],
"ファイル: ":["Files: ","文件：","파일: ","Файлы: "],
"送信中...":["Sending...","发送中...","전송 중...","Отправка..."],
"最終送信: ":["Last sent: ","最后发送：","마지막 전송: ","Последняя отправка: "],
"保存しました":["Saved","已保存","저장했습니다","Сохранено"],
"収集データを全て削除しますか？":["Delete all collected data?","删除所有收集的数据？","수집된 데이터를 모두 삭제하시겠습니까?","Удалить все собранные данные?"],
"送信先にはPCで tools/collector_receiver.py を起動し、そのURLを入力してください。データはJSONL形式で日別ファイルに保存されます（30日で自動削除）":["Run tools/collector_receiver.py on your PC and enter its URL as the destination. Data is saved as daily JSONL files (auto-deleted after 30 days).","在PC上运行 tools/collector_receiver.py 并输入其URL作为发送目标。数据以JSONL格式按日保存（30天后自动删除）。","PC에서 tools/collector_receiver.py를 실행하고 해당 URL을 입력하세요. 데이터는 JSONL 형식으로 날짜별 파일에 저장됩니다(30일 후 자동 삭제).","Запустите tools/collector_receiver.py на ПК и укажите его URL. Данные сохраняются в JSONL-файлы по дням (автоудаление через 30 дней)."],
"📥 PCにZIP保存":["📥 Save ZIP to PC","📥 保存ZIP到PC","📥 PC에 ZIP 저장","📥 Сохранить ZIP на ПК"],
"このPCを送信先に設定":["Set this PC as destination","将此PC设为发送目标","이 PC를 전송 대상으로 설정","Этот ПК как получатель"],
"10分ごとに自動ダウンロード":["Auto-download every 10 min","每10分钟自动下载","10분마다 자동 다운로드","Автозагрузка каждые 10 мин"],
"「PCにZIP保存」はブラウザのダウンロードフォルダに保存されます。「このPCを送信先に設定」はPCで collector_receiver.py を起動している場合に使えます":["\"Save ZIP to PC\" saves to your browser's download folder. \"Set this PC as destination\" works when collector_receiver.py is running on your PC.","「保存ZIP到PC」会保存到浏览器下载文件夹。「将此PC设为发送目标」需在PC上运行 collector_receiver.py。","「PC에 ZIP 저장」은 브라우저 다운로드 폴더에 저장됩니다.「이 PC를 전송 대상으로 설정」은 PC에서 collector_receiver.py 실행 시 사용 가능합니다.","«Сохранить ZIP на ПК» сохраняет в папку загрузок браузера. «Этот ПК как получатель» работает при запущенном collector_receiver.py на ПК."],
"このPCのアドレスを取得できませんでした":["Could not detect this PC's address","无法获取此PC的地址","이 PC의 주소를 가져올 수 없습니다","Не удалось определить адрес этого ПК"],
"送信先URLを入力しました。保存ボタンを押してください":["Destination URL filled in. Press Save.","已填入发送目标URL。请按保存。","전송 대상 URL을 입력했습니다. 저장 버튼을 누르세요.","URL назначения заполнен. Нажмите «Сохранить»."],
"取得に失敗しました":["Failed to get info","获取失败","가져오기 실패","Не удалось получить данные"],
"Googleアカウントで管理者を作成します":["An admin account will be created with your Google account","将使用您的Google账号创建管理员","Google 계정으로 관리자를 생성합니다","Администратор будет создан с вашим аккаунтом Google"],
"Googleでログイン（かんたん）":["Sign in with Google (easy)","使用Google登录（简易）","Google로 로그인(간편)","Войти через Google (проще)"],
"充電中":["Charging","充电中","충전 중","Зарядка"],
"放電中":["Discharging","放电中","방전 중","Разрядка"],
"残量":["Level","剩余电量","잔량","Заряд"],
"電圧":["Voltage","电压","전압","Напряжение"],
"震央マップ":["Epicenter map","震中地图","진앙 지도","Карта эпицентра"],
"消去":["Dismiss","消除","지우기","Скрыть"],
"システム情報（バッテリー/CPU/メモリ/温度）を表示":["Show system info (battery/CPU/memory/temp)","显示系统信息（电池/CPU/内存/温度）","시스템 정보(배터리/CPU/메모리/온도) 표시","Показывать системную информацию (батарея/ЦП/память/температура)"],
"デスクトップ ウィジェット":["Desktop Widget","桌面小部件","데스크톱 위젯","Виджет рабочего стола"],
"アプリの更新":["App Update","应用更新","앱 업데이트","Обновление приложения"],
"更新を確認":["Check for updates","检查更新","업데이트 확인","Проверить обновления"],
"ダウンロード":["Download","下载","다운로드","Скачать"],
"インストール":["Install","安装","설치","Установить"],
"設定のバックアップ":["Settings Backup","设置备份","설정 백업","Резервная копия настроек"],
"ユーザー・壁紙・ショートカット・タスクバー・全設定をJSONで保存/復元します":["Save/restore users, wallpaper, shortcuts, taskbar and all settings as JSON","以JSON保存/恢复用户、壁纸、快捷方式、任务栏和所有设置","사용자,壁纸,바로 가기,작업 표시줄 및 모든 설정을 JSON으로 저장/복원합니다","Сохранение/восстановление пользователей, обоев, ярлыков, панели задач и всех настроек в JSON"],
"エクスポート":["Export","导出","내보내기","Экспорт"],
"インポート":["Import","导入","가져오기","Импорт"],
"新しいバージョンがあります":["New version available","有新版本","새 버전이 있습니다","Доступна новая версия"],
"最新です":["Up to date","已是最新","최신 상태입니다","Установлена последняя версия"],
"確認中":["Checking","检查中","확인 중","Проверка"],
"インポート完了。再読み込みします":["Import complete. Reloading","导入完成。正在重新加载","가져오기 완료. 새로고침합니다","Импорт завершён. Перезагрузка"],
"URLまたはテキストを送信":["Send URL or text","发送URL或文本","URL 또는 텍스트 보내기","Отправить URL или текст"],

/* ===== explorer (Win11 style) ===== */
"新しいフォルダー":["New folder","新建文件夹","새 폴더","Создать папку"],
"すべて選択":["Select all","全选","모두 선택","Выбрать все"],
"自分のフォルダー":["My folder","我的文件夹","내 폴더","Моя папка"],
"タイル表示":["Tiles view","图标视图","타일 보기","Плитки"],
"詳細表示":["Details view","详细信息视图","세부 정보 보기","Таблица"],
"クイック アクセス":["Quick access","快速访问","빠른 액세스","Быстрый доступ"],
"この PC":["This PC","此电脑","이 PC","Этот компьютер"],
"内部ストレージ":["Internal storage","内部存储","내부 저장소","Внутренняя память"],
"共有フォルダー":["Shared folders","共享文件夹","공유 폴더","Общие папки"],
"共有フォルダーを追加":["Add shared folder","添加共享文件夹","공유 폴더 추가","Добавить общую папку"],
"ダウンロード":["Downloads","下载","다운로드","Загрузки"],
"項目がありません":["No items","无项目","항목 없음","Нет элементов"],
"フォルダー":["folders","个文件夹","개 폴더","папок"],
"個のフォルダー、":[" folders, "," 个文件夹，"," 개 폴더, "," папок, "],
"個のファイル":[" files"," 个文件"," 개 파일"," файлов"],
"右クリックでメニュー / ドラッグ&ドロップでアップロード":["Right-click for menu / drag & drop to upload","右键菜单 / 拖放以上传","오른쪽 클릭 메뉴 / 드래그 앤 드롭 업로드","Правый клик — меню / перетащите для загрузки"],
"📦 解凍":["📦 Extract","📦 解压","📦 압축 해제","📦 Распаковать"],
"解凍しますか？":["Extract?","要解压吗？","압축을 해제하시겠습니까?","Распаковать?"],
"個のファイルを解凍しました":[" files extracted"," 个文件已解压"," 개 파일 압축 해제됨"," файлов распаковано"],
"解凍失敗":["Extract failed","解压失败","압축 해제 실패","Ошибка распаковки"],
"閉じる":["Close","关闭","닫기","Закрыть"],
"◀ 前へ":["◀ Prev","◀ 上一个","◀ 이전","◀ Назад"],
"次へ ▶":["Next ▶","下一个 ▶","다음 ▶","Вперёд ▶"],
"⬇ ダウンロード":["⬇ Download","⬇ 下载","⬇ 다운로드","⬇ Скачать"],
"選択:":["Selected:","已选:","선택됨:","Выбрано:"],
"件":[" items"," 项"," 개"," шт."],

/* ===== taskbar quick menu ===== */
"◀ 左へ移動":["◀ Move left","◀ 左移","◀ 왼쪽으로","◀ Влево"],
"右へ移動 ▶":["Move right ▶","右移 ▶","오른쪽으로 ▶","Вправо ▶"],
"ピン留め/ピン解除":["Pin/Unpin","固定/取消固定","고정/고정 해제","Закрепить/Открепить"],
"アイコンのみにする":["Icons only","仅图标","아이콘만 표시","Только значки"],
"ラベルを表示":["Show labels","显示标签","레이블 표시","Показывать подписи"],
"タスクバーカスタマイズ":["Customize taskbar","自定义任务栏","작업 표시줄 사용자 지정","Настроить панель задач"],

/* ===== desktop icons ===== */
"デスクトップアイコンを追加":["Add desktop icon","添加桌面图标","바탕 화면 아이콘 추가","Добавить значок"],
"使い方: ドラッグで移動":["Drag to move","拖动即可移动","드래그하여 이동","Перетащите для перемещения"],
"アイコンをドラッグすると自由に移動できます":["Drag icons to move them freely","拖动图标可自由移动","아이콘을 드래그하면 자유롭게 이동할 수 있습니다","Перетаскивайте значки для свободного перемещения"],
"アイコンの名前:":["Icon name:","图标名称:","아이콘 이름:","Имя значка:"],
"種類を入力: url（ウェブサイト） または folder（フォルダ）":["Type: url (website) or folder","输入类型: url（网站）或 folder（文件夹）","유형 입력: url(웹사이트) 또는 folder(폴더)","Тип: url (сайт) или folder (папка)"],
"フォルダのパス（例: /sdcard/Download）":["Folder path (e.g. /sdcard/Download)","文件夹路径（例: /sdcard/Download）","폴더 경로(예: /sdcard/Download)","Путь к папке (напр. /sdcard/Download)"],
"URL（例: https://example.com）":["URL (e.g. https://example.com)","URL（例: https://example.com）","URL(예: https://example.com)","URL (напр. https://example.com)"],
"削除しますか？":["Delete?","要删除吗？","삭제하시겠습니까?","Удалить?"],

/* ===== widgets ===== */
"システム":["System","系统","시스템","Система"],
"フォトフレーム":["Photo frame","相框","포토 프레임","Фоторамка"],
"都市が見つかりません":["City not found","未找到城市","도시를 찾을 수 없습니다","Город не найден"],
"取得失敗":["Fetch failed","获取失败","가져오기 실패","Ошибка получения"],
"フォルダを開けません":["Cannot open folder","无法打开文件夹","폴더를 열 수 없습니다","Не удалось открыть папку"],
"画像なし:":["No images:","无图片:","이미지 없음:","Нет изображений:"],
"最高/最低":["High/Low","最高/最低","최고/최저","Макс/Мин"],
"湿度/風速":["Humidity/Wind","湿度/风速","습도/풍속","Влажность/Ветер"],
"読込中…":["Loading…","加载中…","불러오는 중…","Загрузка…"],
"天気（Open-Meteo）":["Weather (Open-Meteo)","天气（Open-Meteo）","날씨(Open-Meteo)","Погода (Open-Meteo)"],
"カレンダー":["Calendar","日历","캘린더","Календарь"],
"フォトフレーム（画像スライドショー）":["Photo frame (slideshow)","相框（图片幻灯片）","포토 프레임(슬라이드 쇼)","Фоторамка (слайд-шоу)"],
"都市名（例: Tokyo, Osaka）":["City name (e.g. Tokyo, Osaka)","城市名（例: Tokyo, Osaka）","도시 이름(예: Tokyo, Osaka)","Город (напр. Tokyo, Osaka)"],
"画像フォルダ（例: /sdcard/DCIM/Camera）":["Image folder (e.g. /sdcard/DCIM/Camera)","图片文件夹（例: /sdcard/DCIM/Camera）","이미지 폴더(예: /sdcard/DCIM/Camera)","Папка с изображениями (напр. /sdcard/DCIM/Camera)"],
"このブラウザのデスクトップに表示されます":["Shown on this browser's desktop","显示在此浏览器的桌面上","이 브라우저의 바탕 화면에 표시됩니다","Отображается на рабочем столе этого браузера"],

/* ===== update / backup ===== */
"アプリの更新":["App Update","应用更新","앱 업데이트","Обновление приложения"],
"GitHub Releasesを確認します":["Checks GitHub Releases","检查 GitHub Releases","GitHub Releases를 확인합니다","Проверяет GitHub Releases"],
"更新を確認":["Check for updates","检查更新","업데이트 확인","Проверить обновления"],
"設定のバックアップ":["Settings Backup","设置备份","설정 백업","Резервная копия настроек"],
"エクスポート":["Export","导出","내보내기","Экспорт"],
"インポート":["Import","导入","가져오기","Импорт"],
"確認中...":["Checking...","检查中...","확인 중...","Проверка..."],
"ダウンロード開始...":["Download started...","开始下载...","다운로드 시작...","Загрузка начата..."],
"インストーラーを起動しました":["Installer launched","安装程序已启动","설치 프로그램이 실행되었습니다","Установщик запущен"],
"インポート中...":["Importing...","导入中...","가져오는 중...","Импорт..."],
"失敗:":["Failed:","失败:","실패:","Ошибка:"],
"最新です（":["Up to date (","已是最新（","최신 상태입니다（","Установлена последняя версия（"],
"新しいバージョンがあります: ":["New version available: ","有新版本：","새 버전이 있습니다: ","Доступна новая версия: "],
"（現在 ":["(current ","（当前 ","(현재 ","(текущая "],
"ダウンロード済み":["downloaded","已下载","다운로드됨","скачано"],
"DL失敗: ":["DL failed: ","下载失败: ","다운로드 실패: ","Ошибка загрузки: "],

/* ===== share / inbox ===== */
"URLまたはテキストを入力":["Enter URL or text","输入URL或文本","URL 또는 텍스트 입력","Введите URL или текст"],
"スマホでQRを読み取ると、このURL/テキストがスマホ側に表示されます（開く/コピー）":["Scan the QR with your phone to view this URL/text on it (open/copy)","用手机扫描二维码即可在手机上查看此URL/文本（打开/复制）","휴대폰으로 QR을 스캔하면 이 URL/텍스트가 표시됩니다(열기/복사)","Отсканируйте QR телефоном, чтобы открыть/скопировать этот URL/текст"],
"タブレットからリンクが送られました":["A link was sent from the tablet","平板发送了一个链接","태블릿에서 링크가 전송되었습니다","С планшета отправлена ссылка"],
"タブレットからテキストが送られました":["Text was sent from the tablet","平板发送了文本","태블릿에서 텍스트가 전송되었습니다","С планшета отправлен текст"],
"開く":["Open","打开","열기","Открыть"],
"コピー":["Copy","复制","복사","Копировать"],
"コピーしました":["Copied","已复制","복사됨","Скопировано"],
"無効なリンクです":["Invalid link","链接无效","유효하지 않은 링크입니다","Недействительная ссылка"],
"📁 ファイル":["📁 Files","📁 文件","📁 파일","📁 Файлы"],
"🖥 システム":["🖥 System","🖥 系统","🖥 시스템","🖥 Система"],
"🌤 ":["🌤 ","🌤 ","🌤 ","🌤 "],
"📅 ":["📅 ","📅 ","📅 ","📅 "],
"🖼 フォトフレーム":["🖼 Photo frame","🖼 相框","🖼 포토 프레임","🖼 Фоторамка"],
"（タップでON）":["(tap for ON)","（点击开启）","(탭하여 ON)","(вкл.)"],
"（タップでOFF）":["(tap for OFF)","（点击关闭）","(탭하여 OFF)","(выкл.)"],
"エラー: ":["Error: ","错误：","오류: ","Ошибка: "],
"サイズ: ":["Size: ","大小：","크기: ","Размер: "],
"ダウンロード中":["Downloading","下载中","다운로드 중","Загрузка"],
"失敗":["Failed","失败","실패","Ошибка"],
"失敗: ":["Failed: ","失败：","실패: ","Ошибка: "],
"現在":["current","当前","현재","текущий"],
"確認失敗: ":["Check failed: ","检查失败：","확인 실패: ","Ошибка проверки: "],
"解除に失敗しました":["Failed to remove","移除失败","제거에 실패했습니다","Не удалось удалить"],
"（DL失敗: ":[" (DL failed: ","（下载失败：","(DL 실패: "," (ошибка загрузки: "],
"（ダウンロード済み）":[" (downloaded)","（已下载）","(다운로드됨)"," (загружено)"],
"をゴミ箱に移動しますか？":["move to trash?","移至回收站？","휴지통으로 이동할까요?","переместить в корзину?"],
"ダウンロード":["Download","下载","다운로드","Скачать"],
"インストール中...":["Installing...","安装中...","설치 중...","Установка..."],
"インストールに失敗しました":["Installation failed","安装失败","설치에 실패했습니다","Ошибка установки"],
"未インストール":["Not installed","未安装","미설치","Не установлено"],
"Alpine Linuxをインストールしますか？（約10MBダウンロード）":["Install Alpine Linux? (downloads ~10MB)","要安装Alpine Linux吗？（约下载10MB）","Alpine Linux를 설치하시겠습니까? (약 10MB 다운로드)","Установить Alpine Linux? (загрузка ~10 МБ)"],
"Alpine Linuxをアンインストールしますか？rootfsとprootが削除されます":["Uninstall Alpine Linux? rootfs and proot will be deleted","要卸载Alpine Linux吗？将删除rootfs和proot","Alpine Linux를 제거하시겠습니까? rootfs와 proot가 삭제됩니다","Удалить Alpine Linux? rootfs и proot будут удалены"],
"ゴミ箱":["Trash","回收站","휴지통","Корзина"],
"ゴミ箱を空にする":["Empty trash","清空回收站","휴지통 비우기","Очистить корзину"],
"元に戻す":["Restore","还原","복원","Восстановить"],
"完全に削除":["Delete permanently","永久删除","완전 삭제","Удалить навсегда"],
"完全に削除しますか？（元に戻せません）":["Delete permanently? (cannot be undone)","确定永久删除吗？（无法恢复）","완전히 삭제하시겠습니까? (복구 불가)","Удалить навсегда? (действие необратимо)"],
"ゴミ箱を空にしますか？全て完全に削除されます":["Empty the trash? Everything will be permanently deleted","确定清空回收站吗？所有项目将被永久删除","휴지통을 비우시겠습니까? 모든 항목이 영구 삭제됩니다","Очистить корзину? Все элементы будут удалены навсегда"],
"移動先フォルダ:":["Destination folder:","目标文件夹：","대상 폴더:","Целевая папка:"],
"移動に失敗しました":["Move failed","移动失败","이동에 실패했습니다","Ошибка перемещения"],
"復元に失敗しました":["Restore failed","还原失败","복원에 실패했습니다","Ошибка восстановления"],
"メモを入力...":["Enter a memo...","输入备忘...","메모 입력...","Введите заметку..."],
"自動ロック":["Auto lock","自动锁定","자동 잠금","Автоблокировка"],
"オフ":["Off","关","끔","Выкл"],
"タップして解除":["Tap to unlock","点击解锁","탭하여 잠금 해제","Нажмите для разблокировки"],
"SevTabOS をホーム画面に追加":["Add SevTabOS to home screen","将SevTabOS添加到主屏幕","SevTabOS를 홈 화면에 추가","Добавить SevTabOS на главный экран"],
"絞り込み":["Filter","筛选","필터","Фильтр"],
"メモ":["Memo","备忘","메모","Заметка"],
"インストール":["Install","安装","설치","Установить"],
"移動":["Move","移动","이동","Переместить"],
"リネーム方法: seq=連番, pre=接頭辞, suf=接尾辞\n値:":["Rename method: seq=numbering, pre=prefix, suf=suffix\nValue:","重命名方式：seq=编号, pre=前缀, suf=后缀\n值:","이름 변경 방식: seq=번호, pre=접두사, suf=접미사\n값:","Способ: seq=нумерация, pre=префикс, suf=суффикс\nЗначение:"],
"値を入力してください":["Please enter a value","请输入值","값을 입력하세요","Введите значение"],
"リネームに失敗しました":["Rename failed","重命名失败","이름 변경 실패","Не удалось переименовать"],
"0以上の数値を入力":["Enter a number >= 0","请输入0以上的数字","0 이상의 숫자를 입력하세요","Введите число >= 0"],
"過去24時間の通知レポート":["Notification report (last 24h)","过去24小时通知报告","지난 24시간 알림 리포트","Отчёт об уведомлениях (24 ч)"],
"アプリ別":["By app","按应用","앱별","По приложениям"],
"時間帯別":["By hour","按时段","시간대별","По часам"],
"常駐":["persistent","常驻","상주","постоянные"],
"なし":["None","无","없음","Нет"],
"合計:":["Total:","合计：","합계:","Всего:"],
"画像を読み込み中です":["Image is loading","图片加载中","이미지 로딩 중","Изображение загружается"],
"保存しました: ":["Saved: ","已保存：","저장됨: ","Сохранено: "],
"保存に失敗しました":["Save failed","保存失败","저장 실패","Не удалось сохранить"],
"一括リネーム":["Batch rename","批量重命名","일괄 이름 변경","Пакетное переименование"],
"色:":["Color:","颜色：","색상:","Цвет:"],
"レポート":["Report","报告","리포트","Отчёт"],
"通知はまだありません":["No notifications yet","暂无通知","알림 없음","Нет уведомлений"],
"このZIPはパスワードが必要です。パスワードを入力してください:":["This ZIP requires a password. Enter it:","此ZIP需要密码。请输入密码:","이 ZIP은 비밀번호가 필요합니다. 입력하세요:","Этот ZIP требует пароль. Введите:"],
"パスワードが違います":["Incorrect password","密码错误","비밀번호가 틀립니다","Неверный пароль"],
"パスワードを再入力してください:":["Re-enter password:","请重新输入密码:","비밀번호를 다시 입력하세요:","Введите пароль ещё раз:"],
"名前とURLを入力してください":["Enter name and URL","请输入名称和URL","이름과 URL을 입력하세요","Введите имя и URL"],
"履歴を全て削除しますか？":["Delete all history?","删除全部历史？","모든 기록을 삭제할까요?","Удалить всю историю?"],
"オフライン":["Offline","离线","오프라인","Офлайн"],
"オンライン復帰":["Back online","已恢复在线","온라인 복귀","Снова в сети"],
"送信をキューに保存しました":["Saved to offline queue","已保存到离线队列","오프라인 큐에 저장됨","Сохранено в офлайн-очередь"],
"件のキューを送信しました":["queued items sent","条队列已发送","건의 큐 전송됨","элементов очереди отправлено"],
"クリップボード履歴":["Clipboard history","剪贴板历史","클립보드 기록","История буфера"],
"履歴はまだありません（テキストのコピー/共有メモ保存で記録されます）":["No history yet (recorded when text is copied or memo saved)","暂无历史（复制文本或保存共享备忘时记录）","기록 없음 (텍스트 복사/메모 저장 시 기록됨)","История пуста (записывается при копировании текста)"],
"マルチデバイス":["Multi-device","多设备","다중 기기","Несколько устройств"],
"他のSevTabOSタブレットを登録すると、電池・温度・容量を一覧表示できます（各デバイスで同じユーザー名/パスワードが必要）":["Register other SevTabOS tablets to view battery, temperature and storage (same username/password required on each device)","注册其他SevTabOS平板可查看电量、温度、容量（各设备需相同用户名/密码）","다른 SevTabOS 태블릿을 등록하면 배터리·온도·용량을 한눈에 볼 수 있습니다(각 기기에 동일한 사용자명/비밀번호 필요)","Зарегистрируйте другие планшеты SevTabOS для просмотра батареи, температуры и памяти (нужны те же логин/пароль)"],
"状態を確認中...":["Checking status...","正在检查状态...","상태 확인 중...","Проверка статуса..."],
"登録されたデバイスはありません":["No devices registered","没有已注册的设备","등록된 기기 없음","Нет зарегистрированных устройств"],
"状態更新":["Refresh status","刷新状态","상태 새로고침","Обновить статус"],
"定期タスク":["Scheduled tasks","定时任务","예약 작업","Запланированные задачи"],
"毎日指定時刻に1回実行されます":["Runs once daily at the specified time","每天在指定时间执行一次","매일 지정 시간에 1회 실행","Выполняется ежедневно в указанное время"],
"追加":["Add","添加","추가","Добавить"],
"収集データを送信":["Send collected data","发送收集数据","수집 데이터 전송","Отправить собранные данные"],
"メトリクスを記録":["Record metrics","记录指标","메트릭 기록","Записать метрики"],
"通知履歴をクリア":["Clear notification history","清除通知历史","알림 기록 지우기","Очистить историю уведомлений"],
"ゴミ箱を空にする":["Empty trash","清空回收站","휴지통 비우기","Очистить корзину"],
"有効":["Enabled","启用","사용","Вкл"],
"種類":["Type","类型","유형","Тип"],
"よく使うに追加":["Add to favorites","添加到收藏","즐겨찾기에 추가","В избранное"],
"ピン留めを解除":["Unpin","取消固定","고정 해제","Открепить"],
"未読のみ":["Unread only","仅未读","읽지 않음만","Только непрочитанные"],
"既読":["Mark read","标为已读","읽음 처리","Прочитано"],
"テキストを入力:":["Enter text:","输入文本：","텍스트 입력:","Введите текст:"],
"定型返信:":["Quick reply:","快捷回复：","빠른 답장:","Быстрый ответ:"],
"定型返信（1行に1つ）:":["Quick replies (one per line):","快捷回复（每行一条）：","빠른 답장(줄당 하나):","Быстрые ответы (по одному на строку):"],
"了解です":["OK","好的","알겠습니다","Понятно"],
"ありがとうございます":["Thank you","谢谢","감사합니다","Спасибо"],
"確認します":["I'll check","我确认一下","확인하겠습니다","Проверю"],
"後で返信します":["I'll reply later","稍后回复","나중에 답장하겠습니다","Отвечу позже"],
"ZIPの保存先フォルダ（空欄=ブラウザにダウンロード）:":["ZIP destination folder (empty = download to browser):","ZIP保存位置文件夹（留空=下载到浏览器）：","ZIP 저장 폴더(비우면 브라우저 다운로드):","Папка для ZIP (пусто = скачать в браузер):"],
"保存しました: ":["Saved: ","已保存：","저장됨: ","Сохранено: "],
"地震計":["Seismometer","地震仪","지진계","Сейсмограф"],
"揺れ検知!":["Motion detected!","检测到晃动！","흔들림 감지!","Обнаружено движение!"],
"変換形式 (jpeg/png/webp):":["Format (jpeg/png/webp):","格式 (jpeg/png/webp):","변환 형식 (jpeg/png/webp):","Формат (jpeg/png/webp):"],
"最大幅(px) 空欄=原寸:":["Max width (px), empty = original:","最大宽度(px)，留空=原尺寸：","최대 너비(px), 비우면 원본:","Макс. ширина (px), пусто = оригинал:"],
"jpeg / png / webp のいずれかを入力してください":["Enter jpeg, png or webp","请输入 jpeg、png 或 webp","jpeg, png 또는 webp 중 하나를 입력하세요","Введите jpeg, png или webp"],
"変換完了":["Conversion done","转换完成","변환 완료","Конвертация завершена"],
"変換に失敗しました":["Conversion failed","转换失败","변환 실패","Ошибка конвертации"],
"クリックで拡大":["Click to enlarge","点击放大","클릭하여 확대","Нажмите для увеличения"],
"画像":["Image","图片","이미지","Изображение"],
"履歴はまだありません（テキスト/画像のコピーで記録されます）":["No history yet (recorded when text/images are copied)","暂无历史（复制文本/图片时记录）","기록 없음 (텍스트/이미지 복사 시 기록됨)","История пуста (записывается при копировании текста/изображений)"],
"個数は各ウィジェット右のプルダウンで0〜4個まで設定できます。タイトルをドラッグで移動":["Set 0-4 instances per widget via the dropdown. Drag titles to move","通过下拉菜单可将每个小部件设置为0〜4个。拖动标题可移动","각 위젯 오른쪽 드롭다운에서 0~4개까지 설정 가능. 제목을 드래그해 이동","Задайте 0–4 экземпляра виджета в выпадающем списке. Перетаскивайте заголовки для перемещения"],
"毎日/毎時/毎週のいずれかで実行。実行結果は下のログに記録されます":["Runs daily/hourly/weekly. Results are logged below","可按每天/每小时/每周执行。结果记录在下方日志","매일/매시간/매주 실행. 결과는 아래 로그에 기록","Выполняется ежедневно/ежечасно/еженедельно. Результаты — в журнале ниже"],
"タイマー":["Timer","计时器","타이머","Таймер"],
"同期":["Sync","同步","동기화","Синхронизация"],
"エラー":["Error","错误","오류","Ошибка"],
"天気アラート":["Weather Alert","天气提醒","날씨 알림","Погодное предупреждение"],
"再起動":["Reboot","重启","재부팅","Перезагрузка"],
"シャットダウン":["Shutdown","关机","종료","Выключение"],
"音楽プレイヤー":["Music Player","音乐播放器","음악 플레이어","Музыкальный плеер"],
"QRコードツール":["QR Code Tool","二维码工具","QR 코드 도구","QR-код"],
"ToDo（マルチデバイス同期）":["ToDo (multi-device sync)","待办（多设备同步）","할 일（다중 기기 동기화）","Задачи (синхронизация)"],
"ダウンロード/受信":["Downloads/Inbox","下载/接收","다운로드/받은 파일","Загрузки/Входящие"],
"ダッシュボードモード（kiosk表示）":["Dashboard mode (kiosk)","仪表盘模式（kiosk）","대시보ード 모드(kiosk)","Режим панели (kiosk)"],
"切り取り":["Cut","剪切","잘라내기","Вырезать"],
"貼り付け":["Paste","粘贴","붙여넣기","Вставить"],
"貼り付けに失敗しました":["Paste failed","粘贴失败","붙여넣기 실패","Ошибка вставки"],
"項目を選択してください":["Select items first","请先选择项目","항목을 선택하세요","Сначала выберите элементы"],
"ダウンロードに失敗しました":["Download failed","下载失败","다운로드 실패","Ошибка загрузки"],
"件を削除しますか？（ゴミ箱へ移動）":["Delete items? (moved to trash)","要删除项目吗？（移至回收站）","항목을 삭제하시겠습니까? (휴지통으로 이동)","Удалить элементы? (в корзину)"],
"件削除":[" deleted"," 件已删除","개 삭제됨"," удалено"],
"件失敗":[" failed"," 件失败","개 실패"," не удалось"],
"転送":["Transfer","传送","전송","Передача"],
"再実行":["Re-run","重新执行","다시 실행","Повторить"],
"再実行しました":["Re-run completed","已重新执行","다시 실행했습니다","Повторено"],
"失敗しました":["Failed","失败","실패했습니다","Ошибка"],
"この世代に設定を復元しますか？":["Restore settings to this generation?","要将设置恢复到此世代吗？","이 세대로 설정을 복원하시겠습니까?","Восстановить настройки этого поколения?"],
"復元後はアプリの再起動が必要です":["App restart required after restore","恢复后需要重启应用","복원 후 앱 재시작이 필요합니다","После восстановления требуется перезапуск приложения"],
"復元に失敗しました":["Restore failed","恢复失败","복원 실패","Ошибка восстановления"],
"復元しました。アプリを再起動してください":["Restored. Please restart the app","已恢复。请重启应用","복원했습니다. 앱을 재시작하세요","Восстановлено. Перезапустите приложение"],
"ウィジェット名:":["Widget name:","小组件名称：","위젯 이름:","Имя виджета:"],
"HTML（<div>等。{{タイトル}}は不要）:":["HTML (<div> etc.):","HTML（<div>等）：","HTML(<div> 등):","HTML (<div> и т.д.):"],
"HTML:":["HTML:","HTML：","HTML:","HTML:"],
"JavaScript（任数: w=要素, api(), T(), wGet(), wSet()）:":["JavaScript (args: w=element, api(), T(), wGet(), wSet()):","JavaScript（参数: w=元素, api(), T(), wGet(), wSet()）：","JavaScript(인수: w=요소, api(), T(), wGet(), wSet()):","JavaScript (аргументы: w=элемент, api(), T(), wGet(), wSet()):"],
"JavaScript:":["JavaScript:","JavaScript：","JavaScript:","JavaScript:"],
"履歴はありません":["No history","暂无历史","기록 없음","Нет истории"],
"世代はまだありません（1時間毎に自動作成）":["No generations yet (auto-created hourly)","暂无世代（每小时自动创建）","세대 없음(매시간 자동 생성)","Пока нет поколений (создаются ежечасно)"],
"読み込み中...":["Loading...","加载中...","불러오는 중...","Загрузка..."],
"カスタムウィジェットを追加":["Add custom widget","添加自定义小组件","사용자 지정 위젯 추가","Добавить виджет"],
"なし":["None","无","없음","Нет"],
"HTMLを入力してください":["Please enter HTML","请输入HTML","HTML을 입력하세요","Введите HTML"],
"カスタムウィジェット":["Custom Widget","自定义小组件","사용자 지정 위젯","Пользовательский виджет"],
"プレビュー":["Preview","预览","미리 보기","Предпросмотр"],
"プレビュー更新":["Refresh preview","刷新预览","미리 보기 새로고침","Обновить предпросмотр"],
"登録済み":["Registered","已注册","등록됨","Зарегистрировано"],
"ウィジェットメーカー":["Widget Maker","小组件制作器","위젯 메이커","Конструктор виджетов"],
"メーカーで作成（ノーコード）":["Create with Maker (no-code)","用制作器创建（免代码）","메이커로 만들기(노코드)","Создать в конструкторе (без кода)"],
"コードで作成（上級者）":["Create with code (advanced)","用代码创建（高级）","코드로 만들기(고급)","Создать кодом (для опытных)"],
"パーツ（クリックで選択）":["Parts (click to select)","组件（点击选择）","파츠(클릭하여 선택)","Элементы (нажмите для выбора)"],
"パーツを追加:":["Add parts:","添加组件：","파츠 추가:","Добавить элементы:"],
"パーツを追加してください":["Add some parts first","请先添加组件","파츠를 추가하세요","Сначала добавьте элементы"],
"パーツがありません。下から追加してください":["No parts. Add from below","暂无组件。请从下方添加","파츠가 없습니다. 아래에서 추가하세요","Нет элементов. Добавьте их ниже"],
"このパーツに設定項目はありません":["No settings for this part","此组件没有设置项","이 파츠에는 설정이 없습니다","У этого элемента нет настроек"],
"画像URL未設定":["Image URL not set","未设置图片URL","이미지 URL 미설정","URL изображения не задан"],
"都市が見つかりません":["City not found","找不到城市","도시를 찾을 수 없습니다","Город не найден"],
};

function curLang(){
  let l = null;
  try{ l = localStorage.getItem("sevtabos_lang"); }catch(e){}
  if(!l){
    const n = (navigator.language||"ja").toLowerCase();
    l = n.startsWith("zh")?"zh":n.startsWith("ko")?"ko":n.startsWith("ru")?"ru":n.startsWith("en")?"en":"ja";
  }
  return I18N_LANGS.includes(l)?l:"ja";
}
function T(s){
  const l = curLang();
  if(l==="ja"||s==null) return s;
  const e = STR[s];
  if(!e) return s;
  const i = I18N_LANGS.indexOf(l)-1;
  return e[i]!=null?e[i]:s;
}
function escT(s){ return T(s); }

/* DOM全体のテキストを辞書で置き換え */
function applyI18n(root){
  const scope = root || document.body;
  if(!scope) return;
  const els = [];
  if(scope.nodeType===1) els.push(scope);
  scope.querySelectorAll("*").forEach(el=>els.push(el));
  els.forEach(el=>{
    if(el.children.length===0){
      const t = el.textContent.trim();
      if(t && STR[t]) el.textContent = T(t);
    }
    if(el.tagName==="INPUT"||el.tagName==="TEXTAREA"){
      const p = el.getAttribute("placeholder");
      if(p && STR[p]) el.setAttribute("placeholder", T(p));
    }
    const ti = el.getAttribute("title");
    if(ti && STR[ti]) el.setAttribute("title", T(ti));
  });
  /* 明示的な data-i18n 属性 */
  scope.querySelectorAll("[data-i18n]").forEach(el=>{
    const k = el.getAttribute("data-i18n");
    if(k && STR[k]) el.textContent = T(k);
  });
  /* titlebar .t は img + テキストノード構成 */
  scope.querySelectorAll(".titlebar .t").forEach(el=>{
    el.childNodes.forEach(n=>{
      if(n.nodeType===3){
        const t = n.textContent.trim();
        if(t && STR[t]) n.textContent = T(t);
      }
    });
  });
  if(document.title && STR[document.title]) document.title = T(document.title);
}

/* 言語切替（このブラウザのみ＋サーバー側通知言語も同期） */
function syncLang(){
  try{
    fetch("/api/lang",{method:"POST",headers:{"Content-Type":"application/json"},
      body:JSON.stringify({lang:curLang()})}).catch(()=>{});
  }catch(e){}
}
function setLang(l){
  try{ localStorage.setItem("sevtabos_lang", l); }catch(e){}
  syncLang();
  location.reload();
}

/* ===== timezone ===== */
function curTz(){
  try{ return localStorage.getItem("sevtabos_tz")||""; }catch(e){ return ""; }
}
function setTz(z){
  try{ localStorage.setItem("sevtabos_tz", z||""); }catch(e){}
  if(typeof updateClock==="function") updateClock();
}
function fmtDT(d, withDate){
  const lang = curLang(), tz = curTz()||undefined;
  const loc = I18N_LOCALE[lang]||"ja-JP";
  try{
    if(withDate) return d.toLocaleDateString(loc,{timeZone:tz}) + " " + d.toLocaleTimeString(loc,{hour12:false,timeZone:tz});
    return d.toLocaleTimeString(loc,{hour12:false,timeZone:tz});
  }catch(e){
    return d.toLocaleTimeString("ja-JP",{hour12:false});
  }
}

/* 設定画面の言語/タイムゾーン選択肢を構築 */
function initRegionUI(){
  const langSel = document.getElementById("langSel");
  if(langSel){
    langSel.innerHTML = I18N_LANGS.map(l=>
      `<option value="${l}"${l===curLang()?" selected":""}>${I18N_NAMES[l]}</option>`).join("");
  }
  const tzSel = document.getElementById("tzSel");
  if(tzSel){
    const zones = tzZones();
    const groups = {};
    zones.forEach(z=>{
      const g = z.includes("/")?z.split("/")[0]:"Other";
      (groups[g]=groups[g]||[]).push(z);
    });
    const cur = curTz();
    let html = `<option value="">${T("デバイスのタイムゾーン（自動）")}</option>`;
    Object.keys(groups).sort().forEach(g=>{
      html += `<optgroup label="${g}">` + groups[g].map(z=>
        `<option value="${z}"${z===cur?" selected":""}>${z.replace(/_/g," ")}</option>`).join("") + `</optgroup>`;
    });
    if(cur && !zones.includes(cur)) html += `<option value="${cur}" selected>${cur}</option>`;
    tzSel.innerHTML = html;
  }
}

document.addEventListener("DOMContentLoaded", ()=>{
  syncLang();
  applyI18n();
  initRegionUI();
  /* JSで後から挿入される要素も自動翻訳（MutationObserver・バッチ処理） */
  let pending = [];
  const flush = ()=>{
    const nodes = pending; pending = [];
    nodes.forEach(n=>{ try{ applyI18n(n); }catch(e){} });
  };
  const mo = new MutationObserver(muts=>{
    for(const m of muts){
      m.addedNodes.forEach(n=>{ if(n.nodeType===1) pending.push(n); });
    }
    if(pending.length) requestAnimationFrame(flush);
  });
  mo.observe(document.body, {childList:true, subtree:true});
});
