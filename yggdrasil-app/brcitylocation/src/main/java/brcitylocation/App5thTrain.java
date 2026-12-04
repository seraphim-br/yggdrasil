package brcitylocation;
import org.apache.commons.io.FileUtils;
import org.datavec.api.records.reader.RecordReader;
import org.datavec.api.records.reader.impl.csv.CSVRecordReader;
import org.datavec.api.records.reader.impl.transform.TransformProcessRecordReader;
import org.datavec.api.split.FileSplit;
import org.datavec.api.transform.TransformProcess;
import org.datavec.api.transform.schema.Schema;
import org.datavec.api.writable.Writable;
import org.deeplearning4j.datasets.datavec.RecordReaderDataSetIterator;
import org.deeplearning4j.nn.conf.MultiLayerConfiguration;
import org.deeplearning4j.nn.conf.NeuralNetConfiguration;
import org.deeplearning4j.nn.conf.layers.DenseLayer;
import org.deeplearning4j.nn.conf.layers.OutputLayer;
import org.deeplearning4j.nn.multilayer.MultiLayerNetwork;
import org.deeplearning4j.nn.weights.WeightInit;
import org.deeplearning4j.optimize.listeners.ScoreIterationListener;
import org.nd4j.evaluation.classification.Evaluation;
import org.nd4j.linalg.activations.Activation;
import org.nd4j.linalg.api.ndarray.INDArray;
import org.nd4j.linalg.dataset.DataSet;
import org.nd4j.linalg.dataset.SplitTestAndTrain;
import org.nd4j.linalg.dataset.api.iterator.DataSetIterator;
import org.nd4j.linalg.dataset.api.preprocessor.DataNormalization;
import org.nd4j.linalg.dataset.api.preprocessor.NormalizerStandardize;
import org.nd4j.linalg.dataset.api.preprocessor.serializer.NormalizerSerializer;
import org.nd4j.linalg.learning.config.Adam;
import org.nd4j.linalg.lossfunctions.LossFunctions;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

public class App5thTrain {


    public static final String DIR_ROOT = System.getProperty("user.dir");
    public static final String DIR_APP = DIR_ROOT+"/yggdrasil-app/brcitylocation";
    public static final String DIR_DATA = DIR_ROOT+"/yggdrasil-data/brasil";
    public static final String FILE_FULL = DIR_DATA+"/treino_point_mtree.txt";
    public static final String FILE_TRAIN = DIR_DATA+"/point-mtree-train.bin";
    public static final String FILE_TEST = DIR_DATA+"/point-mtree-test.bin";
    public static final String FILE_NORM = DIR_DATA+"/point-mtree-norm.bin";
    public static final String FILE_NEURAL = DIR_DATA+"/point-mtree-neural.zip";
    public static final String FILE_TRANSFORM = DIR_DATA+"/point-mtree-transform.json";

    public static void main(String[] args) throws IOException, InterruptedException {

        // 1. Parâmetros da base de dados e da rede
        int numLinesToSkip = 0; // Mude para 1 se o iris.txt tiver cabeçalho
        char delimiter = '\t';
        int labelIndex = 2;     // Índice da coluna de classe (0 a 3 são entradas, 4 é a saída)
        int batchSize = 5507;    // Total de amostras na base Iris

        // 2. Leitura do arquivo iris.txt
        RecordReader recordReader = new CSVRecordReader(numLinesToSkip, delimiter);
        recordReader.initialize(new FileSplit(new File(App5thTrain.FILE_FULL)));

        //2.1 Mapear classe presentes
        Set<Integer> classesPresentes = new TreeSet<>();
        while (recordReader.hasNext()) {
            List<Writable> linha = recordReader.next();
            int valor = linha.get(labelIndex).toInt();
            classesPresentes.add(valor);
        }
        int numClassesReais= classesPresentes.size();
        System.out.println("numero classe="+numClassesReais);
        recordReader.close();

        // 2.2 Converter apenas os números presentes para List<String> ordenada
        List<String> categoriasValidas = classesPresentes.stream()
            .map(String::valueOf)
            .collect(Collectors.toList());

        // 2.3 Configurar o Schema e o TransformProcess dinâmico
        Schema schema = new Schema.Builder()
                .addColumnsDouble("latitude", "longitude")
                .addColumnString("pageid")
                .build();

        TransformProcess tp = new TransformProcess.Builder(schema)
                // Converte o texto do pageid para categoria e depois para índice contínuo (0 até total - 1)
                .stringToCategorical("pageid", categoriasValidas)
                .categoricalToInteger("pageid")
                .build();

        // 2.4. Segunda leitura: alimentar a rede neural já com as classes reclassificadas
        RecordReader baseReader = new CSVRecordReader(numLinesToSkip, delimiter);
        baseReader.initialize(new FileSplit(new File(App5thTrain.FILE_FULL)));

        RecordReader transformReader = new TransformProcessRecordReader(baseReader, tp);

        // 2.5 Converte os dados lidos em um DataSet com One-Hot Encoding automático para as classes
        DataSetIterator iterator = new RecordReaderDataSetIterator(
            transformReader, batchSize, labelIndex, numClassesReais
        );
        DataSet allData = iterator.next();
        allData.shuffle(42); // Embaralha os dados usando uma semente fixa

        // 3. Divisão em Treino (80%) e Teste (20%)
        SplitTestAndTrain testAndTrain = allData.splitTestAndTrain(0.80);

        DataSet trainingData = testAndTrain.getTrain();
        trainingData.save(new File(App5thTrain.FILE_TRAIN));

        DataSet testData = testAndTrain.getTest();
        testData.save(new File(App5thTrain.FILE_TEST));

        // 4. Normalização dos dados (Média 0 e Desvio Padrão 1)
        DataNormalization normalizer = new NormalizerStandardize();
        normalizer.fit(trainingData);           // Calcula estatísticas apenas no treino
        normalizer.transform(trainingData);     // Aplica no treino
        normalizer.transform(testData);         // Aplica no teste        
        File normalizerFile = new File(App5thTrain.FILE_NORM);
        NormalizerSerializer.getDefault().write(normalizer, normalizerFile);

        // 5. Configuração da Arquitetura MLP (4 -> 8 -> 3)
        MultiLayerConfiguration conf = new NeuralNetConfiguration.Builder()
                .seed(42)
                .weightInit(WeightInit.XAVIER)
                .updater(new Adam(0.001)) // Otimizador Adam com taxa de aprendizado 0.01
                .list()
                // Camada Oculta (Recebe 4 entradas, possui 8 neurônios e ativação ReLU)
                .layer(new DenseLayer.Builder()
                        .nIn(2)
                        .nOut(128)
                        .activation(Activation.RELU)
                        .build())
                .layer(new DenseLayer.Builder()
                        .nIn(128)
                        .nOut(256)
                        .activation(Activation.RELU)
                        .build())
                .layer(new DenseLayer.Builder()
                        .nIn(256)
                        .nOut(256)
                        .activation(Activation.RELU)
                        .build())
                .layer(new DenseLayer.Builder()
                        .nIn(256)
                        .nOut(128)
                        .activation(Activation.RELU)
                        .build())
                // Camada de Saída (Recebe 8 entradas, possui 3 saídas e ativação Softmax)
                .layer(new OutputLayer.Builder(LossFunctions.LossFunction.MCXENT)
                        .nIn(128)
                        .nOut(numClassesReais)
                        .activation(Activation.SOFTMAX)
                        .build())
                .build();

        // 6. Inicialização e Treinamento do Modelo
        MultiLayerNetwork model = new MultiLayerNetwork(conf);
        model.init();
        // Exibe o erro (loss) a cada 20 iterações
        model.setListeners(new ScoreIterationListener(20));

        int epochs = 200;
        for (int i = 0; i < epochs; i++) {
            model.fit(trainingData);
        }

        model.save(new File(App5thTrain.FILE_NEURAL));

        // 7. Salvando transform process
        String json = tp.toJson();
        FileUtils.writeStringToFile(new File(FILE_TRANSFORM), json, StandardCharsets.UTF_8);
        System.out.println("Mapeamento salvo com sucesso em: " + FILE_TRANSFORM);

        // 7. Avaliação nos dados de teste
        Evaluation eval = new Evaluation(numClassesReais);
        INDArray output = model.output(testData.getFeatures());
        eval.eval(testData.getLabels(), output);

        System.out.println("=== Resultados da Avaliação ===");
        System.out.println(eval.stats());
    }
}