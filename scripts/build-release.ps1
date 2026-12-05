#Requires -Version 5.1
<#
.SYNOPSIS
    One-click signed release build for "Bulgarian A1". Called by build-release.bat.

.DESCRIPTION
    1. Resolves a supported JDK (prefers the Android Studio JBR 21) and the Android SDK.
    2. Writes local.properties and redirects Gradle, Android and temp folders into .build-local\.
    3. Signing bootstrap BEFORE any Gradle task: creates the project's release key on the very first
       build of this new app, or validates the existing key against the trusted fingerprint.
    4. Runs lint, unit tests and assembleRelease through the checked-in Gradle wrapper.
    5. Verifies the APK signer against the fingerprint recorded before the build, plus the
       application id, version, minSdk/targetSdk and the absence of native code.
    6. Publishes the verified APK to dist\app-release.apk. If anything fails, the previous
       verified release stays untouched.

    Nothing outside the project folder is written, except unavoidable tool state that cannot be
    redirected (see README.md). Secrets are never printed or written to logs.

    Compatible with Windows PowerShell 5.1 (keep this file ASCII-only).
#>
[CmdletBinding()]
param()

Set-StrictMode -Version 3.0
$ErrorActionPreference = 'Stop'
$ProgressPreference = 'SilentlyContinue'

$script:Root = [System.IO.Path]::GetFullPath([System.IO.Path]::Combine($PSScriptRoot, '..'))
$script:Utf8 = New-Object System.Text.UTF8Encoding($false)
$script:Latin1 = [System.Text.Encoding]::GetEncoding('ISO-8859-1')
$script:LogWriter = $null
$script:LogPath = $null
$script:Secrets = New-Object System.Collections.Generic.List[string]
$script:SavedEnv = @{}
$script:LockStream = $null
$script:TmpDir = $null
$script:Keytool = $null
$script:Java = $null

# ============================================================================================
# Small helpers
# ============================================================================================

function Get-ProjectPath([string]$Relative) {
    return [System.IO.Path]::GetFullPath([System.IO.Path]::Combine($script:Root, $Relative))
}

function Protect-Text([string]$Text) {
    if ($null -eq $Text) { return '' }
    foreach ($secret in $script:Secrets) {
        if ($secret) { $Text = $Text.Replace($secret, '********') }
    }
    return $Text
}

function Write-Log([string]$Line) {
    if ($null -ne $script:LogWriter) { $script:LogWriter.WriteLine((Protect-Text $Line)) }
}

function Write-Step([string]$Message) {
    Write-Host ''
    Write-Host ('==> ' + $Message) -ForegroundColor Cyan
    Write-Log ('==> ' + $Message)
}

function Write-Info([string]$Message) {
    Write-Host ('    ' + $Message)
    Write-Log ('    ' + $Message)
}

function Write-Warn([string]$Message) {
    Write-Host ('    WARNING: ' + $Message) -ForegroundColor Yellow
    Write-Log ('    WARNING: ' + $Message)
}

function Stop-Build([string]$Message) {
    throw (New-Object System.InvalidOperationException($Message))
}

function New-Directory([string]$Path) {
    if (-not (Test-Path -LiteralPath $Path -PathType Container)) {
        New-Item -ItemType Directory -Path $Path -Force | Out-Null
    }
}

function Set-ProcessEnv([string]$Name, [string]$Value) {
    if (-not $script:SavedEnv.ContainsKey($Name)) {
        $script:SavedEnv[$Name] = [System.Environment]::GetEnvironmentVariable($Name, 'Process')
    }
    [System.Environment]::SetEnvironmentVariable($Name, $Value, 'Process')
}

function Restore-ProcessEnv {
    foreach ($name in @($script:SavedEnv.Keys)) {
        [System.Environment]::SetEnvironmentVariable($name, $script:SavedEnv[$name], 'Process')
    }
    $script:SavedEnv.Clear()
}

function Write-TextFile([string]$Path, [string]$Text) {
    # Write next to the target, then replace it, so a crash never leaves a half-written file.
    $temp = $Path + '.tmp-' + [guid]::NewGuid().ToString('N')
    [System.IO.File]::WriteAllText($temp, $Text, $script:Utf8)
    Move-Item -LiteralPath $temp -Destination $Path -Force
}

function Get-Sha256Hex([byte[]]$Bytes) {
    $sha = [System.Security.Cryptography.SHA256]::Create()
    try { $hash = $sha.ComputeHash($Bytes) } finally { $sha.Dispose() }
    return (-join ($hash | ForEach-Object { $_.ToString('x2') }))
}

function Get-FileSha256([string]$Path) {
    return (Get-FileHash -LiteralPath $Path -Algorithm SHA256).Hash.ToLowerInvariant()
}

function Get-JsonField($Object, [string]$Name, [string]$Where) {
    if ($null -eq $Object -or -not ($Object.PSObject.Properties.Name -contains $Name)) {
        Stop-Build ($Where + ': missing "' + $Name + '"')
    }
    return $Object.$Name
}

function Read-JsonFile([string]$Path) {
    $text = [System.IO.File]::ReadAllText($Path, $script:Utf8)
    try {
        return ($text | ConvertFrom-Json)
    } catch {
        Stop-Build ('Invalid JSON in ' + $Path + ': ' + $_.Exception.Message)
    }
}

# Runs a native program (exe or bat). Output goes to the console (unless -Quiet) and the log.
function Invoke-Native {
    param(
        [Parameter(Mandatory = $true)][string]$FilePath,
        [string[]]$Arguments = @(),
        [switch]$Quiet
    )
    $lines = New-Object System.Collections.Generic.List[string]
    $previous = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    $code = 1
    try {
        & $FilePath @Arguments 2>&1 | ForEach-Object {
            # PowerShell wraps every stderr line of a native program in an ErrorRecord; printed as is,
            # an empty stderr line becomes "System.Management.Automation.RemoteException".
            if ($_ -is [System.Management.Automation.ErrorRecord]) {
                if ($null -ne $_.Exception) { $text = [string]$_.Exception.Message } else { $text = [string]$_ }
            } else {
                $text = [string]$_
            }
            $line = Protect-Text $text
            $lines.Add($line)
            Write-Log $line
            if (-not $Quiet) { Write-Host $line }
        }
        $code = $LASTEXITCODE
    } finally {
        $ErrorActionPreference = $previous
    }
    if ($null -eq $code) { $code = 1 }
    return New-Object PSObject -Property @{ ExitCode = [int]$code; Output = $lines.ToArray() }
}

# ---- Java .properties files (ISO-8859-1 with \uXXXX escapes) ----

function ConvertFrom-PropertiesText([string]$Text) {
    $evaluator = [System.Text.RegularExpressions.MatchEvaluator] {
        param($m)
        $t = $m.Groups[1].Value
        if ($t.Length -eq 5) { return [string][char][System.Convert]::ToInt32($t.Substring(1), 16) }
        switch -CaseSensitive ($t) {
            't' { return "`t" }
            'n' { return "`n" }
            'r' { return "`r" }
            'f' { return "`f" }
            default { return $t }
        }
    }
    return [regex]::Replace($Text, '\\(u[0-9a-fA-F]{4}|.)', $evaluator)
}

function ConvertTo-PropertiesText([string]$Value) {
    $sb = New-Object System.Text.StringBuilder
    foreach ($ch in $Value.ToCharArray()) {
        $code = [int]$ch
        if ($ch -eq [char]'\') { [void]$sb.Append('\\') }
        elseif ($ch -eq [char]':' -or $ch -eq [char]'=' -or $ch -eq [char]'#' -or $ch -eq [char]'!') { [void]$sb.Append('\').Append($ch) }
        elseif ($code -lt 0x20 -or $code -gt 0x7E) { [void]$sb.Append(('\u{0:x4}' -f $code)) }
        else { [void]$sb.Append($ch) }
    }
    return $sb.ToString()
}

function Read-PropertiesFile([string]$Path) {
    $map = @{}
    if (-not (Test-Path -LiteralPath $Path -PathType Leaf)) { return $map }
    foreach ($raw in [System.IO.File]::ReadAllLines($Path, $script:Latin1)) {
        $line = $raw.Trim()
        if ($line.Length -eq 0 -or $line.StartsWith('#') -or $line.StartsWith('!')) { continue }
        $m = [regex]::Match($line, '^((?:\\.|[^=:\s\\])+)\s*[=:\s]\s*(.*)$')
        if ($m.Success) {
            $map[(ConvertFrom-PropertiesText $m.Groups[1].Value)] = (ConvertFrom-PropertiesText $m.Groups[2].Value)
        }
    }
    return $map
}

# ============================================================================================
# 1. Tools
# ============================================================================================

function Get-JavaMajor([string]$JavaHome) {
    $java = [System.IO.Path]::Combine($JavaHome, 'bin', 'java.exe')
    if (-not (Test-Path -LiteralPath $java -PathType Leaf)) { return $null }
    $result = Invoke-Native -FilePath $java -Arguments @('-version') -Quiet
    $m = [regex]::Match(($result.Output -join "`n"), 'version "(\d+)(?:\.(\d+))?')
    if (-not $m.Success) { return $null }
    $major = [int]$m.Groups[1].Value
    if ($major -eq 1 -and $m.Groups[2].Success) { $major = [int]$m.Groups[2].Value }
    return $major
}

function Resolve-Jdk($Config) {
    $toolchain = Get-JsonField $Config 'toolchain' 'build-config.json'
    $preferred = [int](Get-JsonField $toolchain 'jdkPreferredMajor' 'build-config.json toolchain')
    $supported = @((Get-JsonField $toolchain 'jdkSupportedMajors' 'build-config.json toolchain') | ForEach-Object { [int]$_ })

    $candidates = New-Object System.Collections.Generic.List[string]
    $fixed = @(
        $env:JAVA_HOME,
        [System.IO.Path]::Combine([string]$env:ProgramFiles, 'Android', 'Android Studio', 'jbr'),
        [System.IO.Path]::Combine([string]$env:LOCALAPPDATA, 'Programs', 'Android Studio', 'jbr'),
        [System.IO.Path]::Combine([string]$env:ProgramFiles, 'Android', 'Android Studio Preview', 'jbr')
    )
    foreach ($c in $fixed) { if ($c) { $candidates.Add($c) } }
    $toolbox = [System.IO.Path]::Combine([string]$env:LOCALAPPDATA, 'JetBrains', 'Toolbox', 'apps')
    if (Test-Path -LiteralPath $toolbox -PathType Container) {
        Get-ChildItem -LiteralPath $toolbox -Directory -Recurse -Depth 4 -Filter 'jbr' -ErrorAction SilentlyContinue |
            ForEach-Object { $candidates.Add($_.FullName) }
    }

    $fallback = $null
    $seen = @{}
    foreach ($jdkHome in $candidates) {
        $key = $jdkHome.TrimEnd('\').ToLowerInvariant()
        if ($seen.ContainsKey($key)) { continue }
        $seen[$key] = $true
        $major = Get-JavaMajor $jdkHome
        if ($null -eq $major) { continue }
        Write-Log ('    JDK candidate ' + $jdkHome + ' -> ' + $major)
        if ($major -eq $preferred) { return @{ Home = $jdkHome; Major = $major } }
        if (($supported -contains $major) -and $null -eq $fallback) { $fallback = @{ Home = $jdkHome; Major = $major } }
    }
    if ($null -ne $fallback) { return $fallback }
    Stop-Build ('No supported JDK found (needs Java ' + ($supported -join '/') + ', preferably ' + $preferred + '). ' +
        'Install Android Studio (it contains the JBR 21 runtime) or set JAVA_HOME to a JDK ' + $preferred + '.')
}

function Resolve-AndroidSdk($Config) {
    $android = Get-JsonField $Config 'android' 'build-config.json'
    $compileSdk = [int](Get-JsonField $android 'compileSdk' 'build-config.json android')
    $minimum = [version](Get-JsonField $android 'buildToolsMinimum' 'build-config.json android')

    $candidates = New-Object System.Collections.Generic.List[string]
    $local = Read-PropertiesFile (Get-ProjectPath 'local.properties')
    if ($local.ContainsKey('sdk.dir')) { $candidates.Add($local['sdk.dir']) }
    foreach ($c in @($env:ANDROID_HOME, $env:ANDROID_SDK_ROOT,
            [System.IO.Path]::Combine([string]$env:LOCALAPPDATA, 'Android', 'Sdk'),
            [System.IO.Path]::Combine([string]$env:ProgramFiles, 'Android', 'Sdk'))) {
        if ($c) { $candidates.Add($c) }
    }

    $sdk = $null
    foreach ($c in $candidates) {
        $platformJar = [System.IO.Path]::Combine($c, 'platforms', ('android-' + $compileSdk), 'android.jar')
        if (Test-Path -LiteralPath $platformJar -PathType Leaf) { $sdk = [System.IO.Path]::GetFullPath($c); break }
    }
    if ($null -eq $sdk) {
        $found = @($candidates | Where-Object { Test-Path -LiteralPath $_ -PathType Container })
        if ($found.Count -gt 0) {
            Stop-Build ('Android SDK found at ' + $found[0] + ' but "Android SDK Platform ' + $compileSdk + '" is not installed. ' +
                'Install it once in Android Studio: Settings > Languages & Frameworks > Android SDK > SDK Platforms.')
        }
        Stop-Build 'Android SDK not found. Install Android Studio (with its default SDK), then run build-release.bat again.'
    }

    $best = $null
    $buildToolsRoot = [System.IO.Path]::Combine($sdk, 'build-tools')
    if (Test-Path -LiteralPath $buildToolsRoot -PathType Container) {
        foreach ($dir in Get-ChildItem -LiteralPath $buildToolsRoot -Directory) {
            if ($dir.Name -notmatch '^\d+\.\d+\.\d+$') { continue }   # skip previews (rc)
            $v = [version]$dir.Name
            if ($v -lt $minimum) { continue }
            $signerJar = [System.IO.Path]::Combine($dir.FullName, 'lib', 'apksigner.jar')
            $aapt2 = [System.IO.Path]::Combine($dir.FullName, 'aapt2.exe')
            if (-not (Test-Path -LiteralPath $signerJar) -or -not (Test-Path -LiteralPath $aapt2)) { continue }
            if ($null -eq $best -or $v -gt $best.Version) {
                $best = @{ Version = $v; Name = $dir.Name; SignerJar = $signerJar; Aapt2 = $aapt2 }
            }
        }
    }
    if ($null -eq $best) {
        Stop-Build ('Android SDK Build-Tools ' + $minimum + ' or newer are not installed. Install them once in Android Studio: ' +
            'Settings > Languages & Frameworks > Android SDK > SDK Tools > Android SDK Build-Tools.')
    }
    return @{ Path = $sdk; BuildTools = $best }
}

function Update-LocalProperties([string]$SdkPath) {
    $path = Get-ProjectPath 'local.properties'
    $wanted = 'sdk.dir=' + (ConvertTo-PropertiesText $SdkPath)
    $lines = New-Object System.Collections.Generic.List[string]
    $replaced = $false
    if (Test-Path -LiteralPath $path -PathType Leaf) {
        foreach ($line in [System.IO.File]::ReadAllLines($path, $script:Latin1)) {
            if ($line -match '^\s*sdk\.dir\s*[=:]') {
                if (-not $replaced) { $lines.Add($wanted); $replaced = $true }
            } else {
                $lines.Add($line)
            }
        }
    } else {
        $lines.Add('# Generated by scripts/build-release.ps1 - machine-specific, not under version control.')
    }
    if (-not $replaced) { $lines.Add($wanted) }
    $text = ($lines -join "`r`n") + "`r`n"
    $current = $null
    if (Test-Path -LiteralPath $path -PathType Leaf) { $current = [System.IO.File]::ReadAllText($path, $script:Latin1) }
    if ($text -ne $current) {
        $temp = $path + '.tmp-' + [guid]::NewGuid().ToString('N')
        [System.IO.File]::WriteAllText($temp, $text, $script:Latin1)
        Move-Item -LiteralPath $temp -Destination $path -Force
        Write-Info 'local.properties updated'
    }
}

function Assert-ProjectFiles($Config) {
    $toolchain = Get-JsonField $Config 'toolchain' 'build-config.json'
    $gradleVersion = [string](Get-JsonField $toolchain 'gradle' 'build-config.json toolchain')
    foreach ($rel in @('gradlew.bat', 'gradle\wrapper\gradle-wrapper.jar', 'gradle\wrapper\gradle-wrapper.properties',
            'settings.gradle.kts', 'build.gradle.kts', 'app\build.gradle.kts', 'app\proguard-rules.pro')) {
        if (-not (Test-Path -LiteralPath (Get-ProjectPath $rel) -PathType Leaf)) {
            Stop-Build ('Project delivery is incomplete: ' + $rel + ' is missing.')
        }
    }
    $wrapper = [System.IO.File]::ReadAllText((Get-ProjectPath 'gradle\wrapper\gradle-wrapper.properties'), $script:Latin1)
    if ($wrapper -notmatch ('gradle-' + [regex]::Escape($gradleVersion) + '-bin\.zip')) {
        Stop-Build ('gradle-wrapper.properties does not point to the pinned Gradle ' + $gradleVersion + '.')
    }
    $appBuild = [System.IO.File]::ReadAllText((Get-ProjectPath 'app\build.gradle.kts'), $script:Utf8)
    if ($appBuild -notmatch 'signing/release\.properties') {
        Stop-Build 'app\build.gradle.kts is not wired to the project signing configuration (signing/release.properties).'
    }
}

function Assert-GitIgnore {
    $path = Get-ProjectPath '.gitignore'
    $required = @('/signing/*', '!/signing/release-cert.sha256', '!/signing/signing-state.json', '/local.properties', '/.build-local/', '/dist/')
    $existing = @()
    if (Test-Path -LiteralPath $path -PathType Leaf) { $existing = [System.IO.File]::ReadAllLines($path, $script:Utf8) }
    $missing = @($required | Where-Object { $existing -notcontains $_ })
    if ($missing.Count -gt 0) {
        $text = ''
        if ($existing.Count -gt 0) { $text = ($existing -join "`n") + "`n" }
        $header = '# Added by scripts/build-release.ps1 (private signing material and local state)'
        $text += "`n" + $header + "`n" + ($missing -join "`n") + "`n"
        Write-TextFile $path $text
        Write-Info ('.gitignore completed: ' + ($missing -join ', '))
    }
}

# ============================================================================================
# 2. Signing bootstrap (runs before any Gradle task)
# ============================================================================================

function New-RandomSecret {
    $bytes = New-Object byte[] 32   # 256 bits from the OS cryptographic random generator
    $rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
    try { $rng.GetBytes($bytes) } finally { $rng.Dispose() }
    return (-join ($bytes | ForEach-Object { $_.ToString('x2') }))
}

function Protect-SigningDirectory([string]$Dir) {
    try {
        $acl = Get-Acl -LiteralPath $Dir
        $acl.SetAccessRuleProtection($true, $false)
        foreach ($rule in @($acl.Access)) { [void]$acl.RemoveAccessRule($rule) }
        $sids = @(
            [System.Security.Principal.WindowsIdentity]::GetCurrent().User,
            (New-Object System.Security.Principal.SecurityIdentifier('S-1-5-18')),      # SYSTEM
            (New-Object System.Security.Principal.SecurityIdentifier('S-1-5-32-544'))   # Administrators
        )
        foreach ($sid in $sids) {
            $rule = New-Object System.Security.AccessControl.FileSystemAccessRule($sid, 'FullControl', 'ContainerInherit,ObjectInherit', 'None', 'Allow')
            $acl.AddAccessRule($rule)
        }
        Set-Acl -LiteralPath $Dir -AclObject $acl
        Write-Info 'signing\ is readable only by you, SYSTEM and Administrators'
    } catch {
        Write-Warn ('Could not restrict access to the signing folder (' + $_.Exception.Message + '). ' +
            'It is still excluded from Git, but other accounts on this PC may be able to read it.')
    }
}

# Exports the certificate of the key entry and returns its SHA-256 (lower-case hex), or $null.
function Get-CertificateSha256([string]$Keystore, [string]$StoreType, [string]$Alias, [string]$Password) {
    $cert = [System.IO.Path]::Combine($script:TmpDir, ('cert-' + [guid]::NewGuid().ToString('N') + '.der'))
    Set-ProcessEnv 'VISLUPUS_SIGNING_SECRET' $Password
    try {
        $r = Invoke-Native -FilePath $script:Keytool -Quiet -Arguments @('-J-Duser.language=en', '-exportcert', '-noprompt',
            '-keystore', $Keystore, '-storetype', $StoreType, '-alias', $Alias,
            '-storepass:env', 'VISLUPUS_SIGNING_SECRET', '-file', $cert)
        if ($r.ExitCode -ne 0 -or -not (Test-Path -LiteralPath $cert -PathType Leaf)) { return $null }
        return (Get-Sha256Hex ([System.IO.File]::ReadAllBytes($cert)))
    } finally {
        [System.Environment]::SetEnvironmentVariable('VISLUPUS_SIGNING_SECRET', $null, 'Process')
        if (Test-Path -LiteralPath $cert) { Remove-Item -LiteralPath $cert -Force }
    }
}

# Proves that the private key itself (not only the certificate) can be used with the stored password.
function Test-PrivateKeyAccess([string]$Keystore, [string]$StoreType, [string]$Alias, [string]$Password) {
    $csr = [System.IO.Path]::Combine($script:TmpDir, ('check-' + [guid]::NewGuid().ToString('N') + '.csr'))
    Set-ProcessEnv 'VISLUPUS_SIGNING_SECRET' $Password
    try {
        $r = Invoke-Native -FilePath $script:Keytool -Quiet -Arguments @('-J-Duser.language=en', '-certreq', '-noprompt',
            '-keystore', $Keystore, '-storetype', $StoreType, '-alias', $Alias,
            '-storepass:env', 'VISLUPUS_SIGNING_SECRET', '-keypass:env', 'VISLUPUS_SIGNING_SECRET', '-file', $csr)
        return ($r.ExitCode -eq 0 -and (Test-Path -LiteralPath $csr -PathType Leaf))
    } finally {
        [System.Environment]::SetEnvironmentVariable('VISLUPUS_SIGNING_SECRET', $null, 'Process')
        if (Test-Path -LiteralPath $csr) { Remove-Item -LiteralPath $csr -Force }
    }
}

# Validates a keystore + properties pair; returns its certificate fingerprint or stops the build.
function Assert-KeyMaterial([string]$KeystorePath, [string]$PropertiesPath, [string]$What) {
    $props = Read-PropertiesFile $PropertiesPath
    foreach ($k in @('storeFile', 'storePassword', 'keyAlias', 'keyPassword')) {
        if (-not $props.ContainsKey($k) -or [string]::IsNullOrEmpty($props[$k])) {
            Stop-Build ($What + ': ' + [System.IO.Path]::GetFileName($PropertiesPath) + ' is incomplete (' + $k + ').')
        }
    }
    if ($props['storePassword'] -ne $props['keyPassword']) {
        Stop-Build ($What + ': PKCS12 store and key passwords differ; the signing configuration is inconsistent.')
    }
    $script:Secrets.Add($props['storePassword'])
    $storeType = 'PKCS12'
    if ($props.ContainsKey('storeType') -and $props['storeType']) { $storeType = $props['storeType'] }
    $sha = Get-CertificateSha256 $KeystorePath $storeType $props['keyAlias'] $props['storePassword']
    if ($null -eq $sha) { Stop-Build ($What + ': the keystore cannot be opened with the stored password.') }
    if (-not (Test-PrivateKeyAccess $KeystorePath $storeType $props['keyAlias'] $props['storePassword'])) {
        Stop-Build ($What + ': the private key "' + $props['keyAlias'] + '" cannot be used with the stored password.')
    }
    return @{ Sha256 = $sha; Alias = $props['keyAlias']; StoreType = $storeType; StoreFile = $props['storeFile'] }
}

function Write-SigningIdentity([string]$AppId, [hashtable]$Key, [string]$Sha) {
    $dir = Get-ProjectPath 'signing'
    Write-TextFile ([System.IO.Path]::Combine($dir, 'release-cert.sha256')) ($Sha + "`n")
    $state = [ordered]@{
        schemaVersion     = 1
        state             = 'initialized'
        applicationId     = $AppId
        keyAlias          = $Key.Alias
        keystoreFile      = $Key.StoreFile
        keystoreType      = $Key.StoreType
        certificateSha256 = $Sha
        initializedUtc    = [System.DateTime]::UtcNow.ToString('yyyy-MM-ddTHH:mm:ssZ')
        note              = 'Public identity of the release key. The private key (release.p12) and its password file are NOT in Git: keep a private backup.'
    }
    Write-TextFile ([System.IO.Path]::Combine($dir, 'signing-state.json')) (($state | ConvertTo-Json) + "`n")
}

# Consumes the one-time "create a new key" authorization and records the trusted fingerprint.
function Set-BuildConfigIdentity([string]$Sha) {
    $path = Get-ProjectPath 'build-config.json'
    $text = [System.IO.File]::ReadAllText($path, $script:Utf8)
    $new = [regex]::Replace($text, '"policy"\s*:\s*"create-new-on-first-build"', '"policy": "existing"')
    $new = [regex]::Replace($new, '"trustedCertificateSha256"\s*:\s*"[0-9a-fA-F]*"', ('"trustedCertificateSha256": "' + $Sha + '"'))
    if ($new -ne $text) {
        Write-TextFile $path $new
        $check = Read-JsonFile $path
        if ($check.signing.trustedCertificateSha256 -ne $Sha) { Stop-Build 'Could not record the trusted certificate in build-config.json.' }
        Write-Info 'build-config.json: signing policy set to "existing" and fingerprint recorded'
    }
}

function New-ReleaseKey($Signing, [string]$AppId, [string]$PendingDir) {
    New-Directory $PendingDir
    $alias = [string](Get-JsonField $Signing 'keyAlias' 'build-config.json signing')
    $file = [string](Get-JsonField $Signing 'keystoreFile' 'build-config.json signing')
    $keystore = [System.IO.Path]::Combine($PendingDir, $file)
    $properties = [System.IO.Path]::Combine($PendingDir, 'release.properties')
    if ((Test-Path -LiteralPath $keystore) -or (Test-Path -LiteralPath $properties)) {
        Stop-Build ('Unfinished signing setup found in ' + $PendingDir + '. It is kept untouched; restore or remove it manually after checking.')
    }
    $secret = New-RandomSecret
    $script:Secrets.Add($secret)

    Set-ProcessEnv 'VISLUPUS_SIGNING_SECRET' $secret
    try {
        $r = Invoke-Native -FilePath $script:Keytool -Quiet -Arguments @('-J-Duser.language=en', '-genkeypair', '-noprompt',
            '-keystore', $keystore, '-storetype', 'PKCS12', '-alias', $alias,
            '-keyalg', 'RSA', '-keysize', ([string](Get-JsonField $Signing 'keySize' 'build-config.json signing')),
            '-sigalg', 'SHA256withRSA', '-validity', ([string](Get-JsonField $Signing 'validityDays' 'build-config.json signing')),
            '-dname', ([string](Get-JsonField $Signing 'certificateSubject' 'build-config.json signing')),
            '-storepass:env', 'VISLUPUS_SIGNING_SECRET', '-keypass:env', 'VISLUPUS_SIGNING_SECRET')
    } finally {
        [System.Environment]::SetEnvironmentVariable('VISLUPUS_SIGNING_SECRET', $null, 'Process')
    }
    if (-not (Test-Path -LiteralPath $keystore -PathType Leaf)) {
        # No key exists, so no signing identity was created: clean up this run's empty staging folder.
        Remove-Item -LiteralPath $PendingDir -Force -Recurse
        Stop-Build ('keytool could not create the release key (exit ' + $r.ExitCode + '): ' + (($r.Output | Select-Object -Last 2) -join ' '))
    }
    if ($r.ExitCode -ne 0) {
        Stop-Build ('keytool reported an error (exit ' + $r.ExitCode + ') but wrote ' + $keystore + '. It is left for inspection; no other key is created.')
    }
    $propsText = "# PRIVATE release signing credentials for $AppId.`r`n" +
        "# Never commit, upload or share this file. Back it up together with $file.`r`n" +
        "storeFile=$file`r`nstoreType=PKCS12`r`nkeyAlias=$alias`r`nstorePassword=$secret`r`nkeyPassword=$secret`r`n"
    [System.IO.File]::WriteAllText($properties, $propsText, $script:Latin1)
}

function Initialize-Signing($Config) {
    $appId = [string](Get-JsonField (Get-JsonField $Config 'app' 'build-config.json') 'applicationId' 'build-config.json app')
    $signing = Get-JsonField $Config 'signing' 'build-config.json'
    $policy = [string](Get-JsonField $signing 'policy' 'build-config.json signing')
    $configSha = ([string](Get-JsonField $signing 'trustedCertificateSha256' 'build-config.json signing')).ToLowerInvariant()
    $file = [string](Get-JsonField $signing 'keystoreFile' 'build-config.json signing')

    $dir = Get-ProjectPath 'signing'
    $keystore = [System.IO.Path]::Combine($dir, $file)
    $properties = [System.IO.Path]::Combine($dir, 'release.properties')
    $statePath = [System.IO.Path]::Combine($dir, 'signing-state.json')
    $fingerprintPath = [System.IO.Path]::Combine($dir, 'release-cert.sha256')
    $pending = [System.IO.Path]::Combine($dir, '.pending')

    New-Directory $dir

    # ---- Initialized project: validate, never replace ----
    if (Test-Path -LiteralPath $statePath -PathType Leaf) {
        $state = Read-JsonFile $statePath
        $stateSha = ([string](Get-JsonField $state 'certificateSha256' 'signing-state.json')).ToLowerInvariant()
        if ([string](Get-JsonField $state 'applicationId' 'signing-state.json') -ne $appId) {
            Stop-Build ('signing-state.json belongs to "' + $state.applicationId + '", not "' + $appId + '". Refusing to sign.')
        }
        if ($stateSha -notmatch '^[0-9a-f]{64}$') { Stop-Build 'signing-state.json contains an invalid fingerprint.' }
        if ($configSha -and $configSha -ne $stateSha) {
            Stop-Build 'The fingerprint in build-config.json does not match signing\signing-state.json. Refusing to sign.'
        }
        if (Test-Path -LiteralPath $fingerprintPath -PathType Leaf) {
            $fileSha = ([System.IO.File]::ReadAllText($fingerprintPath, $script:Utf8)).Trim().ToLowerInvariant()
            if ($fileSha -ne $stateSha) { Stop-Build 'signing\release-cert.sha256 does not match signing\signing-state.json. Refusing to sign.' }
        } else {
            Write-TextFile $fingerprintPath ($stateSha + "`n")   # public data, deterministic repair
        }
        if (-not (Test-Path -LiteralPath $keystore -PathType Leaf) -or -not (Test-Path -LiteralPath $properties -PathType Leaf)) {
            Stop-Build ('The release key of this app is missing (signing\' + $file + ' and/or signing\release.properties). ' +
                'Restore both files from your private backup. A new key is NOT created: updates of the installed app ' +
                'would be impossible with a different key.')
        }
        $key = Assert-KeyMaterial $keystore $properties 'Release key'
        if ($key.Sha256 -ne $stateSha) {
            Stop-Build 'signing\release.p12 does not contain the recorded release certificate. Restore the original key; no new key is created.'
        }
        if ($policy -ne 'existing' -or -not $configSha) { Set-BuildConfigIdentity $stateSha }
        Write-Info ('Release key reused (SHA-256 ' + $stateSha + ')')
        return $stateSha
    }

    # ---- No state file ----
    $hasKey = Test-Path -LiteralPath $keystore -PathType Leaf
    $hasProps = Test-Path -LiteralPath $properties -PathType Leaf
    $hasPending = Test-Path -LiteralPath $pending -PathType Container

    if ($policy -ne 'create-new-on-first-build') {
        # Existing / distributed app: a key may only be adopted if it matches the trusted fingerprint.
        if ($hasKey -and $hasProps -and $configSha) {
            $key = Assert-KeyMaterial $keystore $properties 'Release key'
            if ($key.Sha256 -ne $configSha) { Stop-Build 'signing\release.p12 does not match the trusted fingerprint in build-config.json. Refusing to sign.' }
            Write-SigningIdentity $appId $key $configSha
            Write-Info 'Signing state restored from the verified existing key'
            return $configSha
        }
        Stop-Build ('This app already has a release identity (build-config.json policy "' + $policy + '") but its signing files are missing. ' +
            'Restore the complete signing folder (release.p12, release.properties, signing-state.json) from your private backup. ' +
            'No new key is created.')
    }

    if ($hasKey -or $hasProps) {
        # A previous first run was interrupted after publishing the key: finish with the SAME key.
        if (-not ($hasKey -and $hasProps)) {
            Stop-Build 'Incomplete signing material in signing\ (key or password file missing). It is left untouched; nothing is replaced.'
        }
        $key = Assert-KeyMaterial $keystore $properties 'Release key'
        if (Test-Path -LiteralPath $fingerprintPath -PathType Leaf) {
            $fileSha = ([System.IO.File]::ReadAllText($fingerprintPath, $script:Utf8)).Trim().ToLowerInvariant()
            if ($fileSha -ne $key.Sha256) { Stop-Build 'signing\release-cert.sha256 does not match signing\release.p12. Nothing is replaced.' }
        }
        Write-SigningIdentity $appId $key $key.Sha256
        Set-BuildConfigIdentity $key.Sha256
        Write-Info 'Completed an interrupted signing initialization with the existing key'
        return $key.Sha256
    }

    if (-not $hasPending) {
        Write-Info 'First build of this new app: creating its permanent release key (RSA 3072, PKCS12, ~33 years)'
        Protect-SigningDirectory $dir
        New-ReleaseKey $signing $appId $pending
    } else {
        Write-Info 'Resuming an interrupted signing initialization'
    }
    $pendingKey = [System.IO.Path]::Combine($pending, $file)
    $pendingProps = [System.IO.Path]::Combine($pending, 'release.properties')
    if (-not (Test-Path -LiteralPath $pendingKey -PathType Leaf) -or -not (Test-Path -LiteralPath $pendingProps -PathType Leaf)) {
        Stop-Build ('Unfinished signing setup in ' + $pending + ' is incomplete (key or password file missing). ' +
            'That key was never used to sign anything. Check the folder, delete it, and run build-release.bat again.')
    }
    $key = Assert-KeyMaterial $pendingKey $pendingProps 'New release key'
    if ($key.StoreFile -ne $file) { Stop-Build 'Pending release.properties refers to an unexpected keystore file.' }

    # Publish: key + password file first, then the public fingerprint, then the state (commit marker).
    Move-Item -LiteralPath $pendingKey -Destination $keystore
    Move-Item -LiteralPath $pendingProps -Destination $properties
    Write-SigningIdentity $appId $key $key.Sha256
    Set-BuildConfigIdentity $key.Sha256
    Remove-Item -LiteralPath $pending -Force -Recurse
    Write-Info ('Release key created: signing\' + $file + '  SHA-256 ' + $key.Sha256)
    Write-Warn 'Back up the whole signing folder privately (e.g. an encrypted USB drive). Without it, future updates cannot be installed over this app.'
    return $key.Sha256
}

# ============================================================================================
# 3-6. Build, verify, publish
# ============================================================================================

function Get-ApkBadging([string]$Aapt2, [string]$Apk) {
    $r = Invoke-Native -FilePath $Aapt2 -Arguments @('dump', 'badging', $Apk) -Quiet
    if ($r.ExitCode -ne 0) { Stop-Build ('aapt2 could not read the APK (exit ' + $r.ExitCode + ').') }
    $text = $r.Output -join "`n"
    $pkg = [regex]::Match($text, "package: name='([^']+)' versionCode='(\d+)' versionName='([^']*)'")
    $min = [regex]::Match($text, "(?m)^(?:sdkVersion|minSdkVersion):'(\d+)'")
    $target = [regex]::Match($text, "(?m)^targetSdkVersion:'(\d+)'")
    if (-not $pkg.Success -or -not $min.Success -or -not $target.Success) { Stop-Build 'Could not read id/version/SDK levels from the APK.' }
    return @{
        Id          = $pkg.Groups[1].Value
        VersionCode = [int]$pkg.Groups[2].Value
        VersionName = $pkg.Groups[3].Value
        MinSdk      = [int]$min.Groups[1].Value
        TargetSdk   = [int]$target.Groups[1].Value
        NativeCode  = [regex]::Match($text, '(?m)^native-code:(.*)$').Groups[1].Value.Trim()
    }
}

function Test-ReleaseApk($Config, [string]$Apk, [hashtable]$Sdk, [string]$TrustedSha) {
    $r = Invoke-Native -FilePath $script:Java -Quiet -Arguments @('-jar', $Sdk.BuildTools.SignerJar, 'verify', '--verbose', '--print-certs', $Apk)
    $text = $r.Output -join "`n"
    if ($r.ExitCode -ne 0) {
        $detail = ($r.Output | Select-Object -First 3) -join ' '
        Stop-Build ('apksigner rejected the APK (exit ' + $r.ExitCode + '): ' + $detail)
    }
    if ($text -notmatch 'Verified using v2 scheme \(APK Signature Scheme v2\): true' -and
        $text -notmatch 'Verified using v3 scheme \(APK Signature Scheme v3\): true') {
        Stop-Build 'The APK is not signed with APK Signature Scheme v2/v3.'
    }
    $signers = [regex]::Match($text, 'Number of signers: (\d+)')
    if (-not $signers.Success -or $signers.Groups[1].Value -ne '1') { Stop-Build 'The APK must have exactly one signer.' }
    $certs = @([regex]::Matches($text, 'Signer #1 certificate SHA-256 digest: ([0-9a-f]{64})') | ForEach-Object { $_.Groups[1].Value })
    if ($certs.Count -lt 1) { Stop-Build 'apksigner did not report the signer certificate.' }
    if ($certs[0] -ne $TrustedSha) {
        Stop-Build ('The APK is signed with an unexpected certificate (' + $certs[0] + '); expected ' + $TrustedSha + '. Not published.')
    }
    Write-Info ('Signature OK: v2/v3, one signer, SHA-256 ' + $certs[0])

    $app = Get-JsonField $Config 'app' 'build-config.json'
    $android = Get-JsonField $Config 'android' 'build-config.json'
    $release = Get-JsonField $Config 'release' 'build-config.json'
    $b = Get-ApkBadging $Sdk.BuildTools.Aapt2 $Apk
    $expect = @(
        @('application id', $b.Id, [string]$app.applicationId),
        @('versionCode', [string]$b.VersionCode, [string]$app.versionCode),
        @('versionName', $b.VersionName, [string]$app.versionName),
        @('minSdk', [string]$b.MinSdk, [string]$android.minSdk),
        @('targetSdk', [string]$b.TargetSdk, [string]$android.targetSdk)
    )
    foreach ($e in $expect) {
        if ($e[1] -ne $e[2]) { Stop-Build ('APK ' + $e[0] + ' is "' + $e[1] + '", expected "' + $e[2] + '".') }
    }
    if ($b.NativeCode -and -not [bool]$release.nativeCodeExpected) {
        Stop-Build ('Unexpected native code in the APK: ' + $b.NativeCode)
    }
    Write-Info ('APK OK: ' + $b.Id + ' ' + $b.VersionName + ' (' + $b.VersionCode + '), minSdk ' + $b.MinSdk + ', targetSdk ' + $b.TargetSdk + ', no native code')
    return $b
}

function Publish-Release([string]$Apk, [hashtable]$Badging, [string]$Sha) {
    $dist = Get-ProjectPath 'dist'
    New-Directory $dist
    $final = [System.IO.Path]::Combine($dist, 'app-release.apk')
    $info = [System.IO.Path]::Combine($dist, 'release-info.json')
    $staging = [System.IO.Path]::Combine($dist, ('.staging-' + [guid]::NewGuid().ToString('N') + '.apk'))
    Copy-Item -LiteralPath $Apk -Destination $staging
    $hash = Get-FileSha256 $Apk
    if ((Get-FileSha256 $staging) -ne $hash) {
        Remove-Item -LiteralPath $staging -Force
        Stop-Build 'Copy of the APK to dist\ is corrupt. The previous release is unchanged.'
    }
    if ((Test-Path -LiteralPath $final -PathType Leaf) -and (Get-FileSha256 $final) -ne $hash) {
        $archive = [System.IO.Path]::Combine($dist, 'archive')
        New-Directory $archive
        $label = (Get-Item -LiteralPath $final).LastWriteTime.ToString('yyyyMMdd-HHmmss')
        if (Test-Path -LiteralPath $info -PathType Leaf) {
            try {
                $old = Read-JsonFile $info
                $label = [string]$old.versionName + '-' + [string]$old.versionCode + '-' + $label
            } catch { Write-Log '    previous release-info.json unreadable' }
        }
        Copy-Item -LiteralPath $final -Destination ([System.IO.Path]::Combine($archive, ('app-release-' + $label + '.apk')))
    }
    Move-Item -LiteralPath $staging -Destination $final -Force
    $bytes = (Get-Item -LiteralPath $final).Length
    Write-TextFile ($final + '.sha256') ($hash + '  app-release.apk' + "`n")
    $meta = [ordered]@{
        applicationId     = $Badging.Id
        versionName       = $Badging.VersionName
        versionCode       = $Badging.VersionCode
        minSdk            = $Badging.MinSdk
        targetSdk         = $Badging.TargetSdk
        bytes             = $bytes
        mebibytes         = [math]::Round($bytes / 1048576, 3)
        sha256            = $hash
        signerSha256      = $Sha
        builtUtc          = [System.DateTime]::UtcNow.ToString('yyyy-MM-ddTHH:mm:ssZ')
    }
    Write-TextFile $info (($meta | ConvertTo-Json) + "`n")
    return @{ Path = $final; Bytes = $bytes; Sha256 = $hash }
}

# Gradle shows only the first lint error. After a failed build, print every error and fatal issue from
# the text reports written by this build (the full report with warnings stays in app\build\reports).
function Show-LintProblems([System.DateTime]$SinceUtc) {
    $buildDir = Get-ProjectPath 'app\build'
    if (-not (Test-Path -LiteralPath $buildDir -PathType Container)) { return }
    $reports = @(Get-ChildItem -LiteralPath $buildDir -Recurse -File -Filter 'lint-results-*.txt' -ErrorAction SilentlyContinue |
        Where-Object { $_.LastWriteTimeUtc -ge $SinceUtc.AddSeconds(-2) })
    if ($reports.Count -eq 0) { return }
    $seen = New-Object 'System.Collections.Generic.HashSet[string]'
    $problems = New-Object System.Collections.Generic.List[string]
    foreach ($report in $reports) {
        $text = [System.IO.File]::ReadAllLines($report.FullName, [System.Text.Encoding]::UTF8)
        for ($i = 0; $i -lt $text.Length; $i++) {
            if ($text[$i] -notmatch ': (Error|Fatal): ') { continue }
            if (-not $seen.Add($text[$i])) { continue }
            $problems.Add($text[$i])
            # Up to two following lines: the offending source line and the ~~~ marker under it.
            for ($j = 1; $j -le 2 -and ($i + $j) -lt $text.Length; $j++) {
                $next = $text[$i + $j]
                if ($next -notmatch '^\s+\S' -or $next -match '^\s*Explanation for issues') { break }
                $problems.Add($next)
            }
        }
    }
    if ($problems.Count -eq 0) { return }
    Write-Host ''
    Write-Host 'Lint errors found by this build:' -ForegroundColor Yellow
    Write-Log 'Lint errors found by this build:'
    foreach ($problem in $problems) {
        Write-Host ('    ' + $problem)
        Write-Log ('    ' + $problem)
    }
    $html = Get-ProjectPath 'app\build\reports\lint-results-release.html'
    if (Test-Path -LiteralPath $html -PathType Leaf) { Write-Info ('Full lint report (with warnings): ' + $html) }
}

function Invoke-ReleaseBuild {
    $config = Read-JsonFile (Get-ProjectPath 'build-config.json')

    Write-Step 'Checking project files'
    Assert-ProjectFiles $config
    Assert-GitIgnore

    Write-Step 'Locating the JDK and the Android SDK'
    $jdk = Resolve-Jdk $config
    $script:Java = [System.IO.Path]::Combine($jdk.Home, 'bin', 'java.exe')
    $script:Keytool = [System.IO.Path]::Combine($jdk.Home, 'bin', 'keytool.exe')
    if (-not (Test-Path -LiteralPath $script:Keytool -PathType Leaf)) { Stop-Build ('keytool.exe is missing in ' + $jdk.Home) }
    Write-Info ('JDK ' + $jdk.Major + ': ' + $jdk.Home)
    $sdk = Resolve-AndroidSdk $config
    Write-Info ('Android SDK: ' + $sdk.Path + ' (build-tools ' + $sdk.BuildTools.Name + ')')
    Update-LocalProperties $sdk.Path

    # Project-local tool state; only this process and its children are affected.
    $local = Get-ProjectPath '.build-local'
    foreach ($d in @('gradle-user-home', 'android-user-home', 'tmp')) { New-Directory ([System.IO.Path]::Combine($local, $d)) }
    Set-ProcessEnv 'JAVA_HOME' $jdk.Home
    Set-ProcessEnv 'PATH' ([System.IO.Path]::Combine($jdk.Home, 'bin') + ';' + $env:PATH)
    Set-ProcessEnv 'GRADLE_USER_HOME' ([System.IO.Path]::Combine($local, 'gradle-user-home'))
    Set-ProcessEnv 'ANDROID_USER_HOME' ([System.IO.Path]::Combine($local, 'android-user-home'))
    Set-ProcessEnv 'ANDROID_HOME' $sdk.Path
    Set-ProcessEnv 'ANDROID_SDK_ROOT' $null       # avoid conflicting SDK locations
    Set-ProcessEnv 'ANDROID_PREFS_ROOT' $null
    Set-ProcessEnv 'ANDROID_SDK_HOME' $null
    Set-ProcessEnv 'TEMP' $script:TmpDir
    Set-ProcessEnv 'TMP' $script:TmpDir

    Write-Step 'Signing bootstrap (before any Gradle task)'
    $trustedSha = Initialize-Signing $config
    if (-not ($trustedSha -is [string]) -or $trustedSha -notmatch '^[0-9a-f]{64}$') {
        Stop-Build 'Internal error: the signing bootstrap did not return a certificate fingerprint.'
    }

    Write-Step 'Gradle: lint, unit tests, signed optimized release build'
    $release = Get-JsonField $config 'release' 'build-config.json'
    $apk = Get-ProjectPath ([string](Get-JsonField $release 'apk' 'build-config.json release'))
    foreach ($stale in @($apk, [System.IO.Path]::Combine([System.IO.Path]::GetDirectoryName($apk), 'output-metadata.json'))) {
        if (Test-Path -LiteralPath $stale -PathType Leaf) { Remove-Item -LiteralPath $stale -Force }
    }
    $started = [System.DateTime]::UtcNow
    $gradleArgs = @('--no-daemon', '--no-configuration-cache', '--console=plain',
        ('-Pvislupus.buildToolsVersion=' + $sdk.BuildTools.Name)) + @((Get-JsonField $release 'gradleTasks' 'build-config.json release') | ForEach-Object { [string]$_ })
    Write-Info ('gradlew.bat ' + ($gradleArgs -join ' '))
    $r = Invoke-Native -FilePath (Get-ProjectPath 'gradlew.bat') -Arguments $gradleArgs
    if ($r.ExitCode -ne 0) {
        Show-LintProblems $started
        Stop-Build ('Gradle failed (exit ' + $r.ExitCode + '). The failing task and its error are shown above and in the log.')
    }
    if (-not (Test-Path -LiteralPath $apk -PathType Leaf)) { Stop-Build ('Gradle finished but the expected APK was not produced: ' + $apk) }
    if ((Get-Item -LiteralPath $apk).LastWriteTimeUtc -lt $started.AddSeconds(-2)) { Stop-Build 'The APK is older than this build (stale output). Not published.' }

    Write-Step 'Verifying the APK'
    $badging = Test-ReleaseApk $config $apk $sdk $trustedSha

    Write-Step 'Publishing'
    $published = Publish-Release $apk $badging $trustedSha
    Write-Host ''
    Write-Host 'BUILD SUCCESSFUL' -ForegroundColor Green
    Write-Info ('APK:      ' + $published.Path)
    Write-Info ('Size:     ' + $published.Bytes + ' bytes (' + [math]::Round($published.Bytes / 1048576, 3) + ' MiB)')
    Write-Info ('SHA-256:  ' + $published.Sha256)
    Write-Info ('App:      ' + $badging.Id + '  ' + $badging.VersionName + ' (versionCode ' + $badging.VersionCode + ')')
    Write-Info ('Signer:   ' + $trustedSha)
    Write-Info 'Install on the phone: copy dist\app-release.apk to the phone and open it, or "adb install -r dist\app-release.apk".'
}

# ============================================================================================
# Main
# ============================================================================================

$exitCode = 1
Push-Location -LiteralPath $script:Root
try {
    $isWindowsHost = ($PSVersionTable.PSEdition -eq 'Desktop') -or ([System.Environment]::OSVersion.Platform -eq [System.PlatformID]::Win32NT)
    if (-not $isWindowsHost) { Stop-Build 'This build script is made for Windows.' }

    $localDir = Get-ProjectPath '.build-local'
    $logs = [System.IO.Path]::Combine($localDir, 'logs')
    $script:TmpDir = [System.IO.Path]::Combine($localDir, 'tmp')
    New-Directory $logs
    New-Directory $script:TmpDir

    try {
        $script:LockStream = [System.IO.File]::Open([System.IO.Path]::Combine($localDir, 'build.lock'),
            [System.IO.FileMode]::OpenOrCreate, [System.IO.FileAccess]::ReadWrite, [System.IO.FileShare]::None)
    } catch {
        Stop-Build 'Another build of this project is running. Wait for it to finish and try again.'
    }

    $script:LogPath = [System.IO.Path]::Combine($logs, ('build-' + [System.DateTime]::Now.ToString('yyyyMMdd-HHmmss') + '.log'))
    $script:LogWriter = New-Object System.IO.StreamWriter($script:LogPath, $false, $script:Utf8)
    $script:LogWriter.AutoFlush = $true
    Get-ChildItem -LiteralPath $logs -Filter 'build-*.log' | Sort-Object Name -Descending | Select-Object -Skip 20 |
        ForEach-Object { Remove-Item -LiteralPath $_.FullName -Force }
    Write-Log ('Project: ' + $script:Root)
    Write-Log ('PowerShell ' + $PSVersionTable.PSVersion + ', started ' + [System.DateTime]::Now.ToString('s'))

    Invoke-ReleaseBuild
    $exitCode = 0
} catch {
    $message = Protect-Text $_.Exception.Message
    Write-Host ''
    Write-Host ('BUILD FAILED: ' + $message) -ForegroundColor Red
    Write-Log ('BUILD FAILED: ' + $message)
    Write-Log (Protect-Text ([string]$_.ScriptStackTrace))
    Write-Host 'The previous verified release in dist\ (if any) was not changed.'
    if ($script:LogPath) { Write-Host ('Log: ' + $script:LogPath) }
} finally {
    Restore-ProcessEnv
    if ($null -ne $script:LogWriter) { $script:LogWriter.Dispose(); $script:LogWriter = $null }
    if ($null -ne $script:LockStream) { $script:LockStream.Dispose(); $script:LockStream = $null }
    Pop-Location
}
exit $exitCode
