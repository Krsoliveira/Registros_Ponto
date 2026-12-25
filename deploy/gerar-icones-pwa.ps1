# Gera os ícones raster com as medidas de favicon.svg no Windows.
param([string]$Diretorio = (Join-Path $PSScriptRoot '../src/main/resources/static'))

$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Drawing
$base = (Resolve-Path -LiteralPath $Diretorio).Path
function Cor([string]$hex) { return [System.Drawing.ColorTranslator]::FromHtml($hex) }
function Caneta([string]$hex, [float]$largura) {
    $p = [System.Drawing.Pen]::new((Cor $hex), $largura)
    $p.StartCap = [System.Drawing.Drawing2D.LineCap]::Round
    $p.EndCap = [System.Drawing.Drawing2D.LineCap]::Round
    $p.LineJoin = [System.Drawing.Drawing2D.LineJoin]::Round
    return $p
}
function Pontos([float[]]$valores) {
    $lista = [System.Collections.Generic.List[System.Drawing.PointF]]::new()
    for ($i = 0; $i -lt $valores.Length; $i += 2) {
        $lista.Add([System.Drawing.PointF]::new($valores[$i], $valores[$i + 1]))
    }
    return ,$lista.ToArray()
}
function Criar-ImagemDoRelogio([int]$tamanho, [bool]$opaco = $false) {
    $alta = [System.Drawing.Bitmap]::new(1024, 1024)
    $g = [System.Drawing.Graphics]::FromImage($alta)
    $branco = Caneta '#ffffff' 10
    $relogio = Caneta '#ffffff' 8
    $visto = Caneta '#ffffff' 7
    $fundo = [System.Drawing.Drawing2D.LinearGradientBrush]::new(
        [System.Drawing.Rectangle]::new(0, 0, 256, 256), (Cor '#0759bb'), (Cor '#06265b'), 45)
    $mistura = [System.Drawing.Drawing2D.ColorBlend]::new(3)
    $mistura.Colors = @((Cor '#0759bb'), (Cor '#07367b'), (Cor '#06265b'))
    $mistura.Positions = @(0, 0.52, 1)
    $fundo.InterpolationColors = $mistura
    $azul = [System.Drawing.SolidBrush]::new((Cor '#008bff'))
    $onda = [System.Drawing.SolidBrush]::new((Cor '#0755c4'))
    try {
        $g.SmoothingMode = [System.Drawing.Drawing2D.SmoothingMode]::AntiAlias
        if ($opaco) { $g.Clear((Cor '#07367b')) }
        $g.ScaleTransform(4, 4)
        $cantos = [System.Drawing.Drawing2D.GraphicsPath]::new()
        try {
            $cantos.AddArc(0,0,96,96,180,90)
            $cantos.AddArc(160,0,96,96,270,90)
            $cantos.AddArc(160,160,96,96,0,90)
            $cantos.AddArc(0,160,96,96,90,90)
            $cantos.CloseFigure()
            $g.SetClip($cantos)
        } finally { $cantos.Dispose() }
        $g.FillRectangle($fundo, 0, 0, 256, 256)
        $curva = [System.Drawing.Drawing2D.GraphicsPath]::new()
        try {
            $curva.AddBezier(77,256,149,241,195,200,256,170)
            $curva.AddLine(256,170,256,256)
            $curva.CloseFigure()
            $g.FillPath($azul, $curva)
            $curva.Reset()
            $curva.AddBezier(125,256,177,242,212,235,256,237)
            $curva.AddLine(256,237,256,256)
            $curva.CloseFigure()
            $g.FillPath($onda, $curva)
            $curva.Reset()
            $curva.AddArc(58,65,38,38,180,90)
            $curva.AddLine(77,65,91,65)
            $g.DrawPath($branco, $curva)
            $curva.Reset()
            $curva.AddLine(58,84,58,165)
            $curva.AddArc(58,146,38,38,180,-90)
            $curva.AddLine(77,184,142,184)
            $g.DrawPath($branco, $curva)
            $curva.Reset()
            $curva.AddArc(147,65,38,38,270,90)
            $curva.AddLine(185,84,185,144)
            $g.DrawPath($branco, $curva)
            $g.DrawLine($branco,111,65,141,65)
            $g.DrawLine($branco,101,50,101,72)
            $g.DrawLine($branco,144,50,144,72)
            $g.DrawArc($relogio,85,98,72,72,72,280)
            $g.DrawLines($relogio, (Pontos @(121,111,121,134,137,146)))
            $g.FillEllipse($azul,141,144,50,50)
            $g.DrawLines($visto, (Pontos @(155,169,163,177,177,161)))
        } finally { $curva.Dispose() }
    } finally {
        $g.Dispose(); $branco.Dispose(); $relogio.Dispose(); $visto.Dispose()
        $fundo.Dispose(); $azul.Dispose(); $onda.Dispose()
    }
    $resultado = [System.Drawing.Bitmap]::new($tamanho, $tamanho)
    $redutor = [System.Drawing.Graphics]::FromImage($resultado)
    try {
        $redutor.InterpolationMode = [System.Drawing.Drawing2D.InterpolationMode]::HighQualityBicubic
        $redutor.DrawImage($alta, 0, 0, $tamanho, $tamanho)
    } finally { $redutor.Dispose(); $alta.Dispose() }
    return $resultado
}
foreach ($tamanho in @(192,512,180)) {
    $arquivo = if ($tamanho -eq 180) { Join-Path $base 'apple-touch-icon.png' }
               else { Join-Path $base "icons/icon-$tamanho.png" }
    $imagem = Criar-ImagemDoRelogio $tamanho ($tamanho -eq 180)
    try { $imagem.Save($arquivo, [System.Drawing.Imaging.ImageFormat]::Png) }
    finally { $imagem.Dispose() }
}
$entradas = @()
foreach ($tamanho in @(16,32,48)) {
    $imagem = Criar-ImagemDoRelogio $tamanho
    $memoria = [System.IO.MemoryStream]::new()
    try {
        $imagem.Save($memoria, [System.Drawing.Imaging.ImageFormat]::Png)
        $entradas += @{ Tamanho = $tamanho; Dados = $memoria.ToArray() }
    } finally { $memoria.Dispose(); $imagem.Dispose() }
}
$saida = [System.IO.BinaryWriter]::new([System.IO.File]::Create((Join-Path $base 'favicon.ico')))
try {
    $saida.Write([uint16]0); $saida.Write([uint16]1); $saida.Write([uint16]$entradas.Count)
    $deslocamento = 6 + 16 * $entradas.Count
    foreach ($entrada in $entradas) {
        $saida.Write([byte]$entrada.Tamanho); $saida.Write([byte]$entrada.Tamanho)
        $saida.Write([byte]0); $saida.Write([byte]0)
        $saida.Write([uint16]1); $saida.Write([uint16]32)
        $saida.Write([uint32]$entrada.Dados.Length); $saida.Write([uint32]$deslocamento)
        $deslocamento += $entrada.Dados.Length
    }
    foreach ($entrada in $entradas) { $saida.Write([byte[]]$entrada.Dados) }
} finally { $saida.Dispose() }
