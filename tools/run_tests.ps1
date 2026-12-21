<#
.SYNOPSIS
    运行本项目的 JVM 单元测试（直接在仓库路径下跑）。

.DESCRIPTION
    为什么需要这个脚本
    ------------------
    本项目位于含中文的路径下。Gradle 启动测试进程时把 classpath 写进一个 @argfile，
    编码取守护进程的默认字符集（UTF-8）；而 JDK 25 的启动器读 @argfile 固定用系统
    ANSI 代码页（简体中文 Windows 是 GBK），不理会 -Dsun.jnu.encoding。中文路径
    于是被解错，所有测试类报 ClassNotFoundException。

    2026-12-20 对照实验确认了修法：让守护进程按系统代码页写 argfile
    （-Dfile.encoding=COMPAT），同一份代码在仓库原路径跑 247 项全绿。
    因此不再把源码镜像到 ASCII 临时目录。项目路径本身是纯 ASCII、或系统代码页
    就是 UTF-8 时，本脚本等价于直接调用 gradle。

    不带该参数直接跑 `gradle test` 时，app/build.gradle.kts 的启动预检会把原因和修法打印出来。

    注意：assembleDebug / assembleRelease 从来不受影响，只有单测任务需要这一步。

.PARAMETER Variant
    debug（默认）或 release。

.PARAMETER Clean
    强制重跑全部任务（--rerun-tasks）。不指定时只保证测试任务本身重跑，编译等沿用 Gradle 的增量判断。

.PARAMETER GradlePath
    显式指定 Gradle 可执行文件。未指定时使用已安装的同版本 Gradle 或项目 wrapper。

.EXAMPLE
    powershell -ExecutionPolicy Bypass -File tools\run_tests.ps1

.EXAMPLE
    powershell -ExecutionPolicy Bypass -File tools\run_tests.ps1 -Variant release -Clean
#>
[CmdletBinding()]
param(
    [ValidateSet('debug', 'release')]
    [string]$Variant = 'debug',

    [switch]$Clean,

    [string]$GradlePath
)

$ErrorActionPreference = 'Stop'

$ProjectRoot = Split-Path -Parent $PSScriptRoot
$Task        = "test${Variant}UnitTest"
$ResultDir   = Join-Path $ProjectRoot "app\build\test-results\${Task}"

function Resolve-Gradle {
    if ($GradlePath) { return (Get-Command $GradlePath -CommandType Application -ErrorAction Stop).Source }
    # 优先用 wrapper；wrapper 首次运行要下 128MB 发行包（国内较慢），
    # 因此若本机 SDK 里已有同版本 gradle 就直接用它。
    $sdkGradle = 'C:\Users\MR\AppData\Local\Android\Sdk\gradle-9.1.0\bin\gradle.bat'
    if (Test-Path $sdkGradle) { return $sdkGradle }
    $wrapper = Join-Path $ProjectRoot 'gradlew.bat'
    if (Test-Path $wrapper) { return $wrapper }
    throw '找不到 gradle：请安装到 SDK 目录，或先生成 wrapper。'
}

function Write-Step($msg) {
    Write-Host "==> $msg" -ForegroundColor Cyan
}

function Get-DaemonJvmArgs {
    # 取 gradle.properties 里的 org.gradle.jvmargs，只把编码换成系统代码页
    $line = Select-String -Path (Join-Path $ProjectRoot 'gradle.properties') `
        -Pattern '^\s*org\.gradle\.jvmargs\s*=\s*(.+)$' | Select-Object -First 1
    $jvmArgs = if ($line) { $line.Matches[0].Groups[1].Value.Trim() } else { '' }
    if ($jvmArgs -match '-Dfile\.encoding=') {
        $jvmArgs = $jvmArgs -replace '-Dfile\.encoding=\S+', '-Dfile.encoding=COMPAT'
    } else {
        $jvmArgs = ($jvmArgs + ' -Dfile.encoding=COMPAT').Trim()
    }
    return $jvmArgs
}

function Test-NeedsCompatDaemon {
    # 项目路径含非 ASCII 字符，且系统 ANSI 代码页不是 UTF-8（65001）时，守护进程才需要换编码
    if ($ProjectRoot -notmatch '[^\x00-\x7F]') { return $false }
    $acp = (Get-ItemProperty 'HKLM:\SYSTEM\CurrentControlSet\Control\Nls\CodePage' -ErrorAction SilentlyContinue).ACP
    return [bool]($acp -and $acp -ne '65001')
}

Write-Step "项目根目录：$ProjectRoot"
Write-Step "目标任务：$Task"

$gradle = Resolve-Gradle
Write-Step "使用 Gradle：$gradle"

# 结果目录是持久的：先清掉上一次的报告，汇总时读到的一定是本次结果
if (Test-Path $ResultDir) { Remove-Item -LiteralPath $ResultDir -Recurse -Force }

$gradleArgs = @($Task, '--no-daemon', '--console=plain')
if ($Clean) { $gradleArgs += '--rerun-tasks' }
if (Test-NeedsCompatDaemon) {
    Write-Step '路径含中文：守护进程按系统代码页写 argfile（-Dfile.encoding=COMPAT）'
    $gradleArgs = @("-Dorg.gradle.jvmargs=$(Get-DaemonJvmArgs)") + $gradleArgs
}

Write-Step '执行单测…'
Push-Location $ProjectRoot
try {
    & $gradle @gradleArgs
    $exitCode = $LASTEXITCODE
} finally {
    Pop-Location
}

# ---- 汇总结果 ----
$total = 0; $failed = 0; $errored = 0; $skipped = 0
$rows = @()

if (Test-Path $ResultDir) {
    foreach ($xml in Get-ChildItem $ResultDir -Filter '*.xml' -ErrorAction SilentlyContinue) {
        [xml]$doc = Get-Content $xml.FullName -Raw -Encoding UTF8
        $suite = $doc.testsuite
        if (-not $suite) { continue }
        $t = [int]$suite.tests; $f = [int]$suite.failures; $e = [int]$suite.errors; $s = [int]$suite.skipped
        $total += $t; $failed += $f; $errored += $e; $skipped += $s
        $status = if (($f + $e) -gt 0) { 'FAIL' } else { 'PASS' }
        $rows += [PSCustomObject]@{
            Suite   = $suite.name
            Tests   = $t
            Failures= $f
            Errors  = $e
            Status  = $status
        }
    }
}

Write-Host ''
Write-Step '测试结果'
$rows | Format-Table -AutoSize | Out-String | Write-Host

if ($total -eq 0) {
    Write-Host "没有收集到任何测试用例 —— 先看上方 Gradle 的输出（多半是编译失败或启动预检拦下）。" -ForegroundColor Red
} else {
    Write-Host ("合计 {0} 个：失败 {1}，错误 {2}，跳过 {3}" -f $total, $failed, $errored, $skipped) -ForegroundColor $(if (($failed + $errored) -gt 0) { 'Red' } else { 'Green' })
}

# ---- 失败用例明细 ----
if (($failed + $errored) -gt 0 -and (Test-Path $ResultDir)) {
    Write-Host ''
    Write-Step '失败明细'
    foreach ($xml in Get-ChildItem $ResultDir -Filter '*.xml' -ErrorAction SilentlyContinue) {
        [xml]$doc = Get-Content $xml.FullName -Raw -Encoding UTF8
        foreach ($tc in $doc.testsuite.testcase) {
            if ($tc.failure -or $tc.error) {
                $msg = if ($tc.failure) { $tc.failure.message } else { $tc.error.message }
                Write-Host ("  [{0}] {1}`n      {2}" -f $doc.testsuite.name, $tc.name, $msg) -ForegroundColor Red
            }
        }
    }
}

if ($total -eq 0 -or ($failed + $errored) -gt 0 -or $exitCode -ne 0) { exit 1 }
exit 0
