# ==========================================
# SideQuest - Configurazione ambiente
# ==========================================

$ErrorActionPreference = "Stop"

$root = Split-Path -Parent $PSScriptRoot
$envPath = Join-Path $root ".env"

# Mantiene la configurazione esistente
if (Test-Path -LiteralPath $envPath) {
    Write-Host "Configurazione esistente preservata."
    exit 0
}

Write-Host "File .env non trovato."
Write-Host "Verifica delle installazioni precedenti..."

# Controlla i container esistenti
$containers = docker ps -a --format "{{.Names}}"

if ($LASTEXITCODE -ne 0) {
    throw "Impossibile verificare i container Docker."
}

# Recupero delle credenziali dal backend
if ($containers -contains "sidequest-backend") {

    Write-Host "Recupero configurazione dal backend..."

    $inspection = docker inspect sidequest-backend

    if ($LASTEXITCODE -ne 0) {
        throw "Impossibile leggere la configurazione."
    }

    $container = ($inspection | ConvertFrom-Json)[0]

    if ($container.Config.Labels.'com.docker.compose.project' -ne "sidequest") {
        throw "Il container appartiene a un altro progetto."
    }

    $required = @(
        "POSTGRES_DB",
        "POSTGRES_USER",
        "POSTGRES_PASSWORD",
        "JWT_SECRET"
    )

    $lines = @()

    foreach ($name in $required) {

        $value = @(
            $container.Config.Env |
            Where-Object { $_ -match "^${name}=.+" }
        )

        if ($value.Count -ne 1) {
            throw "Configurazione incompleta: $name"
        }

        $lines += $value[0]
    }

    Write-Host "Configurazione recuperata."

} else {

    # Controlla la presenza del database precedente
    $volumes = docker volume ls --format "{{.Name}}"

    if ($LASTEXITCODE -ne 0) {
        throw "Impossibile verificare i volumi Docker."
    }

    if (($volumes -contains "sidequest_postgres_data") -or
        ($containers -contains "sidequest-db")) {

        Write-Host "Database precedente rilevato."
        Write-Host "Ripristinare il file .env originale."
        Write-Host "Nessuna nuova credenziale generata."

        exit 1
    }

    # Prima installazione
    Write-Host "Generazione nuove credenziali..."

    $rng = [Security.Cryptography.RandomNumberGenerator]::Create()

    $password = New-Object byte[] 32
    $secret = New-Object byte[] 64

    try {
        $rng.GetBytes($password)
        $rng.GetBytes($secret)
    }
    finally {
        $rng.Dispose()
    }

    $lines = @(
        "POSTGRES_DB=sidequest",
        "POSTGRES_USER=sidequest_user",
        ("POSTGRES_PASSWORD=" +
            [Convert]::ToBase64String($password)),
        ("JWT_SECRET=" +
            [Convert]::ToBase64String($secret))
    )
}

# Salvataggio senza sovrascrivere file esistenti
$encoding = [Text.UTF8Encoding]::new($false)

$stream = [IO.File]::Open(
    $envPath,
    [IO.FileMode]::CreateNew,
    [IO.FileAccess]::Write
)

try {
    $writer = [IO.StreamWriter]::new($stream, $encoding)

    try {
        foreach ($line in $lines) {
            $writer.WriteLine($line)
        }
    }
    finally {
        $writer.Dispose()
    }
}
finally {
    $stream.Dispose()
}

Write-Host "File .env configurato correttamente."