/*
 Copyright (C) 2013     Enzo Seraphim

 This program is free software; you can redistribute it and/or modify
 it under the terms of the GNU Lesser General Public License as published by
 the Free Software Foundation; either version 2 of the License, or
 (at your option) any later version.

 This program is distributed in the hope that it will be useful,
 but WITHOUT ANY WARRANTY; without even the implied warranty of
 MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 GNU Lesser General Public License for more details.

 You should have received a copy of the GNU Lesser General Public License
 along with this program; if not, write to the Free Software
 Foundation, Inc., 59 Temple Place, Suite 330, Boston, MA  02111-1307  USA
 or visit <http://www.gnu.org/licenses/>
 */
package yggdrasil.query;

import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedList;
import java.util.List;
import java.util.Stack;

import yggdrasil.block.MTreeIndex;
import yggdrasil.block.MTreeLeaf;
import yggdrasil.block.Node;
import yggdrasil.storage.Session;
import yggdrasil.meta.Metric;
import yggdrasil.meta.NeuralInput;
import yggdrasil.storage.MTree;

import org.bytedeco.librealsense2.rs2_update_progress_callback;
import org.datavec.api.transform.TransformProcess;
import org.datavec.api.transform.transform.categorical.StringToCategoricalTransform;
import org.deeplearning4j.nn.multilayer.MultiLayerNetwork;
import org.nd4j.linalg.api.ndarray.INDArray;
import org.nd4j.linalg.dataset.api.preprocessor.DataNormalization;
import org.nd4j.linalg.factory.Nd4j;

/**
 *
 * @author Enzo Seraphim <seraphim@unifei.edu.br>
 * @author Thatyana de Faria Piola Seraphim <thatyana@unifei.edu.br>
 * @param <M>
 */
public abstract class PointQueryNeuralMtree
        <M extends Metric<M> & NeuralInput<M>> extends AbstractStrategy<M>{

    private final M object;
    private final DataNormalization dataNormal;
    private final MultiLayerNetwork layerNet;
    private final List<String> categoriasValidas;

    public PointQueryNeuralMtree(MTree<M> mtree, M object, 
            DataNormalization dataNormal, MultiLayerNetwork layerNet, 
            TransformProcess transform) {
        super(mtree);
        this.object = object;
        this.dataNormal=dataNormal;
        this.layerNet=layerNet;
        StringToCategoricalTransform catTransform =
            (StringToCategoricalTransform) transform.getActionList().get(0).getTransform();
        this.categoriasValidas = catTransform.getStateNames();
    }

    @Override
    public Collection<M> solve() {
        Session se = this.getStructure().getWorkspace().openSession();
        List<M> result = new LinkedList<>();

        int total;
        MTreeLeaf<M> leaf;
        long pageid;
        int i =0;


        // Criar nova entrada Mtree learn
        INDArray entradaMTree = Nd4j.expandDims(
            Nd4j.create(object.getInput()), 0);
        //normalizar a nova entrada
        dataNormal.transform(entradaMTree);
        // Realizar a inferência (previsão)
        INDArray saidaMTree = layerNet.output(entradaMTree);
        // classes de probabilidades (indice é a classe)
        double[] probabilidades = saidaMTree.toDoubleVector();
        // Cria um array com os índices das classes (0, 1, 2, ...)
        Integer[] indices = new Integer[probabilidades.length];
        for (i = 0; i < probabilidades.length; i++) {
            indices[i] = i;
        }

        // Ordena os índices pela probabilidade em ordem decrescente
        //TODO: mudar para sort INDArray
        Arrays.sort(indices, (a, b) -> Double.compare(probabilidades[b], probabilidades[a]));
        i=0;
        while((i<indices.length) && (probabilidades[indices[i]]>0.01)){
            pageid=Integer.parseInt(categoriasValidas.get(indices[i]));

            //System.out.println("pageid="+pageid+" proba="+probabilidades[indices[i]]);
            Node node = se.load(pageid);
            // pq pode inferir um nó que não é folha ser resposta para o novo dado
            // pensar em não treinar somente as classes existentes, ou seja,
            // treinar somente pageid folhas e ser reversível
            if(MTreeLeaf.matchNodeType(node)){
                leaf = new MTreeLeaf<>(node, this.getStructure().getObjectClass());
                total = leaf.readNumberOfKeys();
                for (int j = 0; j < total; j++) {
                    M build = leaf.buildKey(j);
                    if (object.distanceTo(build)<=0.0) {
                        result.add(build);
                    }
                }
            }
            i++;
            break;
        }
        se.close();
        return result;
    }

}
