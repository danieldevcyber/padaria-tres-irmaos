package br.com.padaria3irmaos.report;

import br.com.padaria3irmaos.model.DomainException;
import net.sf.jasperreports.engine.*;
import net.sf.jasperreports.engine.data.JRMapCollectionDataSource;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import java.util.*;

import static br.com.padaria3irmaos.model.DomainException.require;

/** Modelos compilados pelo Maven. A origem dos dados é a consulta autorizada do aplicativo. */
public final class JasperReportEngine {
    private JasperReportEngine() {}

    public static JasperPrint fill(String template, List<Map<String,Object>> rows, String filters,
                                   String author, String issuedAt, String summary) {
        try (var model = JasperReportEngine.class.getResourceAsStream("/reports/" + template + ".jasper");
             var image = JasperReportEngine.class.getResourceAsStream("/images/brand.png")) {
            require(model != null && image != null, "Modelo ou logo ausente. Recompile o projeto com o Maven.");
            var logo = new BufferedImage(160,160,BufferedImage.TYPE_INT_ARGB);
            var graphics = logo.createGraphics();
            try {
                graphics.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                graphics.drawImage(ImageIO.read(image),0,0,160,160,null);
            } finally {
                graphics.dispose();
            }
            Map<String,Object> params = new HashMap<>();
            params.put(JRParameter.REPORT_LOCALE, Locale.forLanguageTag("pt-BR"));
            params.put(JRParameter.REPORT_TIME_ZONE, TimeZone.getTimeZone("America/Sao_Paulo"));
            params.put("LOGO",logo);
            params.put("EMISSAO","Emitido em " + issuedAt + "  (São Paulo)");
            params.put("RESPONSAVEL","Por " + author);
            params.put("FILTROS",filters);
            params.put("RESUMO",summary);
            return JasperFillManager.fillReport(model, params, new JRMapCollectionDataSource(new ArrayList<>(rows)));
        } catch (JRException | IOException e) {
            throw new DomainException("Não foi possível gerar o relatório. Confira o modelo instalado.",e);
        }
    }

    /** Publica somente um PDF completo, depois de revalidar o acesso. */
    public static void export(JasperPrint document, Path file, Runnable beforePublish) {
        Path target = file.toAbsolutePath();
        require(target.getFileName() != null && target.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".pdf"),
                "Escolha um arquivo PDF.");
        try {
            var temp = Files.createTempFile(target.getParent(), ".padaria-", ".tmp");
            try {
                try (var out = Files.newOutputStream(temp)) {
                    JasperExportManager.exportReportToPdfStream(document,out);
                }
                require(!Thread.currentThread().isInterrupted(), "Geração interrompida.");
                beforePublish.run();
                require(!Thread.currentThread().isInterrupted(), "Geração interrompida.");
                try {
                    Files.move(temp,target,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
                } catch (AtomicMoveNotSupportedException e) {
                    Files.move(temp,target,StandardCopyOption.REPLACE_EXISTING);
                }
            } finally {
                Files.deleteIfExists(temp);
            }
        } catch (JRException | IOException e) {
            throw new DomainException("Não foi possível salvar o PDF. Confira a pasta e se o arquivo está em uso.",e);
        }
    }
}
