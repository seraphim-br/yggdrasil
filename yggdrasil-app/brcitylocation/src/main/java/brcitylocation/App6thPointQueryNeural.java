package brcitylocation;

import java.io.BufferedReader;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.StringTokenizer;

import org.apache.commons.io.FileUtils;
import org.datavec.api.transform.TransformProcess;
import org.deeplearning4j.nn.multilayer.MultiLayerNetwork;
import org.deeplearning4j.util.ModelSerializer;
import org.nd4j.linalg.dataset.api.preprocessor.DataNormalization;
import org.nd4j.linalg.dataset.api.preprocessor.serializer.NormalizerSerializer;

import yggdrasil.query.PointQueryNeuralMtree;
import yggdrasil.storage.File;
import yggdrasil.storage.MTree;

public class App6thPointQueryNeural {

    public static void main(String[] args) throws Exception {
        BufferedReader txtFile = new BufferedReader(
                new InputStreamReader(new FileInputStream(App1stInsert.FILE_BASE)));

        File f1 = new File(App1stInsert.FILE_MTREE);
        MTree<PointCity> mtree = new MTree<PointCity>(f1){};

        PointCity pointCity = new PointCity();
        StringTokenizer tok;

        // Carrega normalizador, rede neural e TransformProcess gerados no App5thTrain
        DataNormalization normalMTree =  NormalizerSerializer.getDefault().restore(
            App5thTrain.FILE_NORM);
        MultiLayerNetwork layerMtree = ModelSerializer.restoreMultiLayerNetwork(
            App5thTrain.FILE_NEURAL);

        String transformJson = FileUtils.readFileToString(
                new java.io.File(App5thTrain.FILE_TRANSFORM), StandardCharsets.UTF_8);
        TransformProcess tp = TransformProcess.fromJson(transformJson);


        int i = 0;
        int error=0;
        while (txtFile.ready()) {
            if (i % 1000 == 0) {
                System.out.println(i);
            }
            tok = new StringTokenizer(txtFile.readLine(), "\t");
            pointCity.setName(tok.nextToken());
            pointCity.setLatitude(Double.parseDouble(tok.nextToken()));
            pointCity.setLongitude(Double.parseDouble(tok.nextToken()));

            PointQueryNeuralMtree<PointCity> pointQuery =
                    new PointQueryNeuralMtree<PointCity>(mtree, pointCity, normalMTree, layerMtree, tp){};
            Collection<PointCity> res = pointQuery.solve();
            if(!res.isEmpty()){
                PointCity objRes = res.iterator().next();
                if (objRes.distanceTo(pointCity)==0.0){
                    StringBuilder linha= new StringBuilder();
                    linha.append(objRes.getLatitude()).append('\t');
                    linha.append(objRes.getLongitude()).append('\t');
                    
                    linha.append(objRes.getLeafPageId());
                }else{
                    System.out.println("error:"+i);
                    error++;
                }
            }else{
                System.out.println("error:"+i);
                error++;
            }
            i++;
        }
        txtFile.close();
        System.out.println("total error="+error);
    }
}